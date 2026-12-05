package in.maithilart.maithileventbus.service;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.exception.MaithilException;
import in.maithilart.maithileventbus.dto.EventDeliveryResponse;
import in.maithilart.maithileventbus.dto.EventManagementSummaryResponse;
import in.maithilart.maithileventbus.dto.EventResponse;
import in.maithilart.maithileventbus.dto.EventStatsResponse;
import in.maithilart.maithileventbus.dto.EventSubscriptionResponse;
import in.maithilart.maithileventbus.dto.SubscriptionUpsertRequest;
import in.maithilart.maithileventbus.entity.CommunicatorDelivery;
import in.maithilart.maithileventbus.entity.CommunicatorEvent;
import in.maithilart.maithileventbus.entity.CommunicatorSubscription;
import in.maithilart.maithileventbus.repository.CommunicatorDeliveryRepository;
import in.maithilart.maithileventbus.repository.CommunicatorEventRepository;
import in.maithilart.maithileventbus.repository.CommunicatorSubscriptionRepository;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;

@Service
public class EventAdminService {

	private static final Set<String> EDITABLE_EVENT_STATUSES = Set.of("PENDING_DISPATCH", "DISPATCHED", "CANCELLED",
			"FAILED");

	private final CommunicatorEventRepository eventRepository;
	private final CommunicatorDeliveryRepository deliveryRepository;
	private final CommunicatorSubscriptionRepository subscriptionRepository;
	private final Executor dbReadExecutor;

	public EventAdminService(CommunicatorEventRepository eventRepository,
			CommunicatorDeliveryRepository deliveryRepository,
			CommunicatorSubscriptionRepository subscriptionRepository) {
		this(eventRepository, deliveryRepository, subscriptionRepository, Runnable::run);
	}

	@Autowired
	public EventAdminService(CommunicatorEventRepository eventRepository,
			CommunicatorDeliveryRepository deliveryRepository,
			CommunicatorSubscriptionRepository subscriptionRepository,
			@Qualifier("maithilDbReadExecutor") Executor dbReadExecutor) {
		this.eventRepository = eventRepository;
		this.deliveryRepository = deliveryRepository;
		this.subscriptionRepository = subscriptionRepository;
		this.dbReadExecutor = dbReadExecutor != null ? dbReadExecutor : Runnable::run;
	}

	public Page<EventResponse> findEvents(String status, String eventType, String entityType, String publisher,
			String query, int page, int size, String sortBy, String direction) {

		int safePage = Math.max(page, 0);
		int safeSize = Math.min(Math.max(size, 1), 100);
		Sort sort = Sort.by("asc".equalsIgnoreCase(direction) ? Sort.Direction.ASC : Sort.Direction.DESC,
				StringUtils.hasText(sortBy) ? sortBy : "createdAt");
		Pageable pageable = PageRequest.of(safePage, safeSize, sort);

		return eventRepository.findAll(buildSpec(status, eventType, entityType, publisher, query), pageable)
				.map(event -> toEventResponse(event, false));
	}

	public EventResponse getEvent(UUID eventId) {
		CommunicatorEvent event = getRequiredEvent(eventId);
		return toEventResponse(event, true);
	}

	public List<EventResponse> getLiveFeed(int limit) {
		Pageable pageable = PageRequest.of(0, Math.min(Math.max(limit, 1), 50), Sort.by(Sort.Direction.DESC, "createdAt"));
		return eventRepository.findAll(pageable).map(event -> toEventResponse(event, false)).getContent();
	}

	public EventStatsResponse getStats() {
		var fPendingDispatch = CompletableFuture.supplyAsync(() -> eventRepository.countByStatus("PENDING_DISPATCH"), dbReadExecutor);
		var fDispatched = CompletableFuture.supplyAsync(() -> eventRepository.countByStatus("DISPATCHED"), dbReadExecutor);
		var fDeliveryPending = CompletableFuture.supplyAsync(() -> deliveryRepository.countByStatus("PENDING"), dbReadExecutor);
		var fDeliverySuccess = CompletableFuture.supplyAsync(() -> deliveryRepository.countByStatus("SUCCESS"), dbReadExecutor);
		var fDeliveryDead = CompletableFuture.supplyAsync(() -> deliveryRepository.countByStatus("DEAD_LETTER"), dbReadExecutor);
		var fDeliveryInProgress = CompletableFuture.supplyAsync(() -> deliveryRepository.countByStatus("IN_PROGRESS"), dbReadExecutor);

		CompletableFuture.allOf(
				fPendingDispatch, fDispatched, fDeliveryPending,
				fDeliverySuccess, fDeliveryDead, fDeliveryInProgress).join();

		EventStatsResponse response = new EventStatsResponse();
		response.setPendingDispatch(fPendingDispatch.join());
		response.setDispatched(fDispatched.join());
		response.setDeliveryPending(fDeliveryPending.join());
		response.setDeliverySuccess(fDeliverySuccess.join());
		response.setDeliveryDeadLetter(fDeliveryDead.join());
		response.setDeliveryInProgress(fDeliveryInProgress.join());
		return response;
	}

	public EventManagementSummaryResponse getManagementSummary() {
		var fEventStatus = CompletableFuture.supplyAsync(eventRepository::countByEventStatus, dbReadExecutor);
		var fDeliveryStatus = CompletableFuture.supplyAsync(deliveryRepository::countByDeliveryStatus, dbReadExecutor);
		var fEventType = CompletableFuture.supplyAsync(eventRepository::countByEventType, dbReadExecutor);
		var fPublisher = CompletableFuture.supplyAsync(eventRepository::countByPublisher, dbReadExecutor);
		var fDeadLetters = CompletableFuture.supplyAsync(deliveryRepository::countDeadLettersBySubscriber, dbReadExecutor);

		CompletableFuture.allOf(fEventStatus, fDeliveryStatus, fEventType, fPublisher, fDeadLetters).join();

		EventManagementSummaryResponse response = new EventManagementSummaryResponse();
		response.setEventStatus(fEventStatus.join());
		response.setDeliveryStatus(fDeliveryStatus.join());
		response.setEventTypeVolume(fEventType.join());
		response.setPublisherVolume(fPublisher.join());
		response.setSubscriberDeadLetters(fDeadLetters.join());
		return response;
	}

	public Page<EventDeliveryResponse> findDeliveries(String status, String subscriberName, String eventType,
			String query, int page, int size, String sortBy, String direction) {
		int safePage = Math.max(page, 0);
		int safeSize = Math.min(Math.max(size, 1), 100);
		Sort sort = Sort.by("asc".equalsIgnoreCase(direction) ? Sort.Direction.ASC : Sort.Direction.DESC,
				StringUtils.hasText(sortBy) ? sortBy : "createdAt");
		Pageable pageable = PageRequest.of(safePage, safeSize, sort);
		return deliveryRepository.findAll(buildDeliverySpec(status, subscriberName, eventType, query), pageable)
				.map(this::toDeliveryResponse);
	}

	public List<EventSubscriptionResponse> getSubscriptions() {
		return subscriptionRepository.findAll(Sort.by(Sort.Direction.ASC, "subscriberName", "eventType")).stream()
				.map(this::toSubscriptionResponse)
				.toList();
	}

	@Transactional
	public EventSubscriptionResponse updateSubscriptionStatus(UUID subscriptionId, Boolean active) {
		if (active == null) {
			throw new MaithilException(MaithilConstants.INVALID_REQUEST, "Subscription active status is required");
		}
		CommunicatorSubscription subscription = subscriptionRepository.findById(subscriptionId)
				.orElseThrow(() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND, "Subscription not found"));
		subscription.setActive(active);
		return toSubscriptionResponse(subscriptionRepository.save(subscription));
	}

	@Transactional
	public EventSubscriptionResponse upsertSubscription(SubscriptionUpsertRequest request) {
		if (request == null || !StringUtils.hasText(request.getSubscriberName())
				|| !StringUtils.hasText(request.getEventType())) {
			throw new MaithilException(MaithilConstants.INVALID_REQUEST,
					"subscriberName and eventType are required");
		}
		String subscriber = request.getSubscriberName().trim();
		String eventType = request.getEventType().trim().toUpperCase(Locale.ROOT);
		boolean active = request.getActive() == null || request.getActive();

		CommunicatorSubscription subscription = subscriptionRepository
				.findBySubscriberNameAndEventType(subscriber, eventType)
				.orElseGet(() -> {
					CommunicatorSubscription sub = new CommunicatorSubscription();
					sub.setSubscriptionId(UUID.randomUUID());
					sub.setSubscriberName(subscriber);
					sub.setEventType(eventType);
					sub.setCreatedAt(Instant.now());
					return sub;
				});
		subscription.setActive(active);
		return toSubscriptionResponse(subscriptionRepository.save(subscription));
	}

	@Transactional
	public EventDeliveryResponse retryDelivery(UUID deliveryId) {
		CommunicatorDelivery delivery = deliveryRepository.findById(deliveryId)
				.orElseThrow(() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND, "Delivery not found"));
		if ("SUCCESS".equalsIgnoreCase(delivery.getStatus())) {
			throw new MaithilException(MaithilConstants.INVALID_REQUEST,
					"Successful delivery cannot be retried");
		}
		delivery.setStatus("PENDING");
		delivery.setNextRetryAt(Instant.now());
		delivery.setErrorMessage(null);
		return toDeliveryResponse(deliveryRepository.save(delivery));
	}

	@Transactional
	public EventResponse replayEvent(UUID eventId) {
		CommunicatorEvent original = getRequiredEvent(eventId);
		CommunicatorEvent replay = new CommunicatorEvent();
		replay.setEventId(UUID.randomUUID());
		replay.setEventType(original.getEventType());
		replay.setEntityType(original.getEntityType());
		replay.setEntityId(original.getEntityId());
		replay.setPayload(original.getPayload());
		replay.setMetadata(original.getMetadata());
		replay.setPayloadVersion(original.getPayloadVersion());
		replay.setIdempotencyKey(original.getIdempotencyKey() + "-replay-" + Instant.now().toEpochMilli());
		replay.setPublisher(original.getPublisher());
		replay.setCorrelationId(original.getCorrelationId());
		replay.setStatus("PENDING_DISPATCH");
		replay.setCreatedAt(Instant.now());
		return toEventResponse(eventRepository.save(replay), false);
	}

	@Transactional
	public EventResponse updateEventStatus(UUID eventId, String status) {
		if (!StringUtils.hasText(status)) {
			throw new MaithilException(MaithilConstants.INVALID_REQUEST, "Status is required");
		}
		String normalized = status.trim().toUpperCase(Locale.ROOT);
		if (!EDITABLE_EVENT_STATUSES.contains(normalized)) {
			throw new MaithilException(MaithilConstants.INVALID_REQUEST, "Unsupported event status");
		}

		CommunicatorEvent event = getRequiredEvent(eventId);
		event.setStatus(normalized);
		return toEventResponse(eventRepository.save(event), true);
	}

	private CommunicatorEvent getRequiredEvent(UUID eventId) {
		return eventRepository.findById(eventId)
				.orElseThrow(() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND, "Event not found"));
	}

	private Specification<CommunicatorEvent> buildSpec(String status, String eventType, String entityType,
			String publisher, String query) {
		return (root, criteriaQuery, cb) -> {
			List<Predicate> predicates = new java.util.ArrayList<>();

			if (StringUtils.hasText(status) && !"ALL".equalsIgnoreCase(status)) {
				predicates.add(cb.equal(root.get("status"), status.trim()));
			}
			if (StringUtils.hasText(eventType) && !"ALL".equalsIgnoreCase(eventType)) {
				predicates.add(cb.equal(root.get("eventType"), eventType.trim()));
			}
			if (StringUtils.hasText(entityType) && !"ALL".equalsIgnoreCase(entityType)) {
				predicates.add(cb.equal(root.get("entityType"), entityType.trim()));
			}
			if (StringUtils.hasText(publisher) && !"ALL".equalsIgnoreCase(publisher)) {
				predicates.add(cb.equal(root.get("publisher"), publisher.trim()));
			}
			if (StringUtils.hasText(query)) {
				String like = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
				predicates.add(cb.or(cb.like(cb.lower(root.get("eventType")), like),
						cb.like(cb.lower(root.get("entityType")), like),
						cb.like(cb.lower(root.get("entityId")), like),
						cb.like(cb.lower(root.get("publisher")), like),
						cb.like(cb.lower(root.get("idempotencyKey")), like)));
			}

			return cb.and(predicates.toArray(new Predicate[0]));
		};
	}

	private Specification<CommunicatorDelivery> buildDeliverySpec(String status, String subscriberName,
			String eventType, String query) {
		return (root, criteriaQuery, cb) -> {
			List<Predicate> predicates = new java.util.ArrayList<>();
			Join<CommunicatorDelivery, CommunicatorEvent> eventJoin = root.join("event");
			Join<CommunicatorDelivery, CommunicatorSubscription> subscriptionJoin = root.join("subscription");

			if (StringUtils.hasText(status) && !"ALL".equalsIgnoreCase(status)) {
				predicates.add(cb.equal(root.get("status"), status.trim()));
			}
			if (StringUtils.hasText(subscriberName) && !"ALL".equalsIgnoreCase(subscriberName)) {
				predicates.add(cb.equal(subscriptionJoin.get("subscriberName"), subscriberName.trim()));
			}
			if (StringUtils.hasText(eventType) && !"ALL".equalsIgnoreCase(eventType)) {
				predicates.add(cb.equal(eventJoin.get("eventType"), eventType.trim()));
			}
			if (StringUtils.hasText(query)) {
				String like = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
				predicates.add(cb.or(cb.like(cb.lower(eventJoin.get("eventType")), like),
						cb.like(cb.lower(eventJoin.get("entityType")), like),
						cb.like(cb.lower(eventJoin.get("entityId")), like),
						cb.like(cb.lower(eventJoin.get("publisher")), like),
						cb.like(cb.lower(subscriptionJoin.get("subscriberName")), like),
						cb.like(cb.lower(root.get("errorMessage")), like)));
			}

			return cb.and(predicates.toArray(new Predicate[0]));
		};
	}

	private EventResponse toEventResponse(CommunicatorEvent event, boolean includeDeliveries) {
		EventResponse response = new EventResponse();
		response.setEventId(event.getEventId());
		response.setEventType(event.getEventType());
		response.setEntityType(event.getEntityType());
		response.setEntityId(event.getEntityId());
		response.setPayload(event.getPayload());
		response.setMetadata(event.getMetadata());
		response.setPayloadVersion(event.getPayloadVersion());
		response.setIdempotencyKey(event.getIdempotencyKey());
		response.setPublisher(event.getPublisher());
		response.setCorrelationId(event.getCorrelationId());
		response.setStatus(event.getStatus());
		response.setCreatedAt(event.getCreatedAt());

		if (includeDeliveries) {
			response.setDeliveries(deliveryRepository.findByEventEventId(event.getEventId()).stream()
					.map(this::toDeliveryResponse)
					.toList());
		}

		return response;
	}

	private EventDeliveryResponse toDeliveryResponse(CommunicatorDelivery delivery) {
		EventDeliveryResponse response = new EventDeliveryResponse();
		response.setDeliveryId(delivery.getDeliveryId());
		response.setEventId(delivery.getEvent().getEventId());
		response.setSubscriptionId(delivery.getSubscription().getSubscriptionId());
		response.setSubscriberName(delivery.getSubscription().getSubscriberName());
		response.setStatus(delivery.getStatus());
		response.setAttemptCount(delivery.getAttemptCount());
		response.setMaxRetry(delivery.getMaxRetry());
		response.setNextRetryAt(delivery.getNextRetryAt());
		response.setLastAttemptedAt(delivery.getLastAttemptedAt());
		response.setProcessedAt(delivery.getProcessedAt());
		response.setErrorMessage(delivery.getErrorMessage());
		response.setCreatedAt(delivery.getCreatedAt());
		return response;
	}

	private EventSubscriptionResponse toSubscriptionResponse(CommunicatorSubscription subscription) {
		EventSubscriptionResponse response = new EventSubscriptionResponse();
		response.setSubscriptionId(subscription.getSubscriptionId());
		response.setSubscriberName(subscription.getSubscriberName());
		response.setEventType(subscription.getEventType());
		response.setActive(subscription.getActive());
		response.setCreatedAt(subscription.getCreatedAt());
		return response;
	}
}
