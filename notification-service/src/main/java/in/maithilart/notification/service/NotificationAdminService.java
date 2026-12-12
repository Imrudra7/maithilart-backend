package in.maithilart.notification.service;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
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
import in.maithilart.notification.dto.NotificationAdminResponse;
import in.maithilart.notification.dto.NotificationDeliveryAdminResponse;
import in.maithilart.notification.dto.NotificationRecipientResponse;
import in.maithilart.notification.dto.NotificationStatsResponse;
import in.maithilart.notification.dto.NotificationTemplateAdminResponse;
import in.maithilart.notification.dto.TemplateUpsertRequest;
import in.maithilart.notification.entity.Notification;
import in.maithilart.notification.entity.NotificationDelivery;
import in.maithilart.notification.entity.NotificationRecipient;
import in.maithilart.notification.entity.channel.EmailNotification;
import in.maithilart.notification.entity.channel.PushNotification;
import in.maithilart.notification.entity.channel.SmsNotification;
import in.maithilart.notification.entity.channel.WhatsappNotification;
import in.maithilart.notification.entity.template.EmailTemplate;
import in.maithilart.notification.entity.template.NotificationTemplate;
import in.maithilart.notification.entity.template.PushTemplate;
import in.maithilart.notification.entity.template.SmsTemplate;
import in.maithilart.notification.entity.template.WhatsappTemplate;
import in.maithilart.notification.repository.NotificationDeliveryRepository;
import in.maithilart.notification.repository.NotificationRecipientRepository;
import in.maithilart.notification.repository.NotificationRepository;
import in.maithilart.notification.repository.channel.EmailNotificationRepository;
import in.maithilart.notification.repository.channel.PushNotificationRepository;
import in.maithilart.notification.repository.channel.SmsNotificationRepository;
import in.maithilart.notification.repository.channel.WhatsappNotificationRepository;
import in.maithilart.notification.repository.template.EmailTemplateRepository;
import in.maithilart.notification.repository.template.NotificationTemplateRepository;
import in.maithilart.notification.repository.template.PushTemplateRepository;
import in.maithilart.notification.repository.template.SmsTemplateRepository;
import in.maithilart.notification.repository.template.WhatsappTemplateRepository;
import jakarta.persistence.criteria.Predicate;

@Service
public class NotificationAdminService {

	private static final Set<String> DELIVERY_RETRYABLE_STATUSES = Set.of("PENDING", "FAILED", "DEAD_LETTER",
			"IN_PROGRESS");

	@Value("${brevo.sender.email:notifications@maithilart.in}")
	private String defaultSenderEmail;

	@Value("${brevo.sender.name:Maithil Art}")
	private String defaultSenderName;

	private final NotificationRepository notificationRepository;
	private final NotificationDeliveryRepository deliveryRepository;
	private final NotificationRecipientRepository recipientRepository;
	private final NotificationTemplateRepository templateRepository;
	private final EmailTemplateRepository emailTemplateRepository;
	private final EmailNotificationRepository emailNotificationRepository;
	private final WhatsappTemplateRepository whatsappTemplateRepository;
	private final SmsTemplateRepository smsTemplateRepository;
	private final PushTemplateRepository pushTemplateRepository;
	private final WhatsappNotificationRepository whatsappNotificationRepository;
	private final SmsNotificationRepository smsNotificationRepository;
	private final PushNotificationRepository pushNotificationRepository;
	private final Executor dbReadExecutor;

	@Autowired
	public NotificationAdminService(NotificationRepository notificationRepository,
			NotificationDeliveryRepository deliveryRepository, NotificationRecipientRepository recipientRepository,
			NotificationTemplateRepository templateRepository, EmailTemplateRepository emailTemplateRepository,
			EmailNotificationRepository emailNotificationRepository,
			WhatsappTemplateRepository whatsappTemplateRepository, SmsTemplateRepository smsTemplateRepository,
			PushTemplateRepository pushTemplateRepository, WhatsappNotificationRepository whatsappNotificationRepository,
			SmsNotificationRepository smsNotificationRepository, PushNotificationRepository pushNotificationRepository,
			@Qualifier("maithilDbReadExecutor") Executor dbReadExecutor) {
		this.notificationRepository = notificationRepository;
		this.deliveryRepository = deliveryRepository;
		this.recipientRepository = recipientRepository;
		this.templateRepository = templateRepository;
		this.emailTemplateRepository = emailTemplateRepository;
		this.emailNotificationRepository = emailNotificationRepository;
		this.whatsappTemplateRepository = whatsappTemplateRepository;
		this.smsTemplateRepository = smsTemplateRepository;
		this.pushTemplateRepository = pushTemplateRepository;
		this.whatsappNotificationRepository = whatsappNotificationRepository;
		this.smsNotificationRepository = smsNotificationRepository;
		this.pushNotificationRepository = pushNotificationRepository;
		this.dbReadExecutor = dbReadExecutor != null ? dbReadExecutor : Runnable::run;
	}

	public Page<NotificationAdminResponse> findNotifications(String status, String channel, String query, int page,
			int size, String sortBy, String direction) {
		Pageable pageable = pageable(page, size, sortBy, direction);
		return notificationRepository.findAll(notificationSpec(status, channel, query), pageable)
				.map(notification -> toNotificationResponse(notification, false));
	}

	public NotificationAdminResponse getNotification(UUID notificationId) {
		return toNotificationResponse(getRequiredNotification(notificationId), true);
	}

	public Page<NotificationDeliveryAdminResponse> findDeliveries(String status, String query, int page, int size,
			String sortBy, String direction) {
		Pageable pageable = pageable(page, size, sortBy, direction);
		return deliveryRepository.findAll(deliverySpec(status, query), pageable).map(this::toDeliveryResponse);
	}

	public Page<NotificationTemplateAdminResponse> findTemplates(String channel, Boolean active, String query, int page,
			int size, String sortBy, String direction) {
		Pageable pageable = pageable(page, size, sortBy, direction);
		return templateRepository.findAll(templateSpec(channel, active, query), pageable).map(this::toTemplateResponse);
	}

	public NotificationStatsResponse getStats() {
		var fPendingNotif = CompletableFuture.supplyAsync(
				() -> notificationRepository.countByNotificationStatus(MaithilConstants.PENDING_STATUS), dbReadExecutor);
		var fSentNotif = CompletableFuture.supplyAsync(
				() -> notificationRepository.countByNotificationStatus(MaithilConstants.PROCESSED_STATUS), dbReadExecutor);
		var fFailedNotif = CompletableFuture.supplyAsync(
				() -> notificationRepository.countByNotificationStatus(MaithilConstants.FAILED_STATUS), dbReadExecutor);
		var fPendingDlv = CompletableFuture.supplyAsync(
				() -> deliveryRepository.countByStatus(MaithilConstants.PENDING_STATUS), dbReadExecutor);
		var fSuccessDlv = CompletableFuture.supplyAsync(
				() -> deliveryRepository.countByStatus(MaithilConstants.SUCCESS), dbReadExecutor);
		var fDeadDlv = CompletableFuture.supplyAsync(
				() -> deliveryRepository.countByStatus("DEAD_LETTER"), dbReadExecutor);
		var fActiveTpl = CompletableFuture.supplyAsync(
				() -> templateRepository.countByActive(Boolean.TRUE), dbReadExecutor);
		var fPausedTpl = CompletableFuture.supplyAsync(
				() -> templateRepository.countByActive(Boolean.FALSE), dbReadExecutor);
		var fStatusGroup = CompletableFuture.supplyAsync(
				notificationRepository::countByStatusGroup, dbReadExecutor);
		var fDeliveryGroup = CompletableFuture.supplyAsync(
				deliveryRepository::countByStatusGroup, dbReadExecutor);
		var fChannelGroup = CompletableFuture.supplyAsync(
				notificationRepository::countByChannelGroup, dbReadExecutor);

		CompletableFuture.allOf(fPendingNotif, fSentNotif, fFailedNotif, fPendingDlv, fSuccessDlv,
				fDeadDlv, fActiveTpl, fPausedTpl, fStatusGroup, fDeliveryGroup, fChannelGroup).join();

		NotificationStatsResponse response = new NotificationStatsResponse();
		response.setPendingNotifications(fPendingNotif.join());
		response.setSentNotifications(fSentNotif.join());
		response.setFailedNotifications(fFailedNotif.join());
		response.setPendingDeliveries(fPendingDlv.join());
		response.setSuccessDeliveries(fSuccessDlv.join());
		response.setDeadLetterDeliveries(fDeadDlv.join());
		response.setActiveTemplates(fActiveTpl.join());
		response.setPausedTemplates(fPausedTpl.join());
		response.setNotificationStatus(fStatusGroup.join());
		response.setDeliveryStatus(fDeliveryGroup.join());
		response.setChannelVolume(fChannelGroup.join());
		return response;
	}

	@Transactional
	public NotificationDeliveryAdminResponse retryDelivery(UUID deliveryId) {
		NotificationDelivery delivery = deliveryRepository.findById(deliveryId)
				.orElseThrow(() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND, "Notification delivery not found"));
		String status = delivery.getStatus() == null ? "" : delivery.getStatus().trim().toUpperCase(Locale.ROOT);
		if (MaithilConstants.SUCCESS.equals(status)) {
			throw new MaithilException(MaithilConstants.INVALID_REQUEST, "Successful delivery cannot be retried");
		}
		if (!DELIVERY_RETRYABLE_STATUSES.contains(status)) {
			throw new MaithilException(MaithilConstants.INVALID_REQUEST, "Delivery status cannot be retried");
		}
		delivery.setStatus(MaithilConstants.PENDING_STATUS);
		delivery.setNextRetryAt(Instant.now());
		delivery.setErrorMessage(null);
		return toDeliveryResponse(deliveryRepository.save(delivery));
	}

	@Transactional
	public NotificationTemplateAdminResponse updateTemplateStatus(UUID templateId, Boolean active) {
		if (active == null) {
			throw new MaithilException(MaithilConstants.INVALID_REQUEST, "Template active status is required");
		}
		NotificationTemplate template = templateRepository.findById(templateId)
				.orElseThrow(() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND, "Notification template not found"));
		template.setActive(active);
		return toTemplateResponse(templateRepository.save(template));
	}

	@Transactional
	public NotificationTemplateAdminResponse upsertTemplate(TemplateUpsertRequest request) {
		if (request == null || !StringUtils.hasText(request.getTemplateKey())
				|| !StringUtils.hasText(request.getChannel())) {
			throw new MaithilException(MaithilConstants.INVALID_REQUEST,
					"templateKey and channel are required");
		}
		String templateKey = request.getTemplateKey().trim().toUpperCase(Locale.ROOT);
		String channel = request.getChannel().trim().toUpperCase(Locale.ROOT);
		validateChannelPayload(channel, request);

		NotificationTemplate template = templateRepository
				.findFirstByTemplateKeyAndChannelOrderByVersionDesc(templateKey, channel)
				.orElse(null);

		if (template == null) {
			template = new NotificationTemplate();
			template.setTemplateKey(templateKey);
			template.setChannel(channel);
			template.setVersion(1);
			template.setActive(request.getActive() != null ? request.getActive() : Boolean.TRUE);
		} else {
			int nextVersion = template.getVersion() == null ? 1 : template.getVersion() + 1;
			template.setVersion(nextVersion);
			if (request.getActive() != null) {
				template.setActive(request.getActive());
			}
		}

		NotificationTemplate saved = templateRepository.save(template);
		saveChannelTemplate(saved.getId(), templateKey, channel, request);
		return toTemplateResponse(saved);
	}

	private void validateChannelPayload(String channel, TemplateUpsertRequest request) {
		switch (channel) {
		case MaithilConstants.EMAIL -> {
			if (!StringUtils.hasText(request.getSubject()) || !StringUtils.hasText(request.getHtmlBody())) {
				throw new MaithilException(MaithilConstants.INVALID_REQUEST,
						"EMAIL template requires subject and htmlBody");
			}
		}
		case MaithilConstants.WHATSAPP -> {
			if (!StringUtils.hasText(request.getBodyTemplate())
					&& !StringUtils.hasText(request.getProviderTemplateName())) {
				throw new MaithilException(MaithilConstants.INVALID_REQUEST,
						"WHATSAPP template requires bodyTemplate or providerTemplateName");
			}
		}
		case MaithilConstants.SMS -> {
			if (!StringUtils.hasText(request.getMessage())) {
				throw new MaithilException(MaithilConstants.INVALID_REQUEST, "SMS template requires message");
			}
		}
		case MaithilConstants.PUSH -> {
			if (!StringUtils.hasText(request.getTitle()) || !StringUtils.hasText(request.getBody())) {
				throw new MaithilException(MaithilConstants.INVALID_REQUEST,
						"PUSH template requires title and body");
			}
		}
		default -> throw new MaithilException(MaithilConstants.INVALID_REQUEST,
				"Unsupported notification channel: " + channel);
		}
	}

	private void saveChannelTemplate(UUID templateId, String templateKey, String channel,
			TemplateUpsertRequest request) {
		switch (channel) {
		case MaithilConstants.EMAIL -> {
			EmailTemplate emailTemplate = emailTemplateRepository.findById(templateId).orElseGet(EmailTemplate::new);
			emailTemplate.setTemplateId(templateId);
			emailTemplate.setSubject(request.getSubject().trim());
			emailTemplate.setHtmlBody(request.getHtmlBody());
			emailTemplate.setTextBody(request.getTextBody());
			emailTemplateRepository.save(emailTemplate);
		}
		case MaithilConstants.WHATSAPP -> {
			WhatsappTemplate waTemplate = whatsappTemplateRepository.findById(templateId)
					.orElseGet(WhatsappTemplate::new);
			waTemplate.setTemplateId(templateId);
			String providerName = StringUtils.hasText(request.getProviderTemplateName())
					? request.getProviderTemplateName().trim()
					: templateKey.toLowerCase(Locale.ROOT);
			String languageCode = StringUtils.hasText(request.getLanguageCode())
					? request.getLanguageCode().trim()
					: "en";
			waTemplate.setProviderTemplateName(providerName);
			waTemplate.setLanguageCode(languageCode);
			waTemplate.setBodyTemplate(request.getBodyTemplate());
			whatsappTemplateRepository.save(waTemplate);
		}
		case MaithilConstants.SMS -> {
			SmsTemplate smsTemplate = smsTemplateRepository.findById(templateId).orElseGet(SmsTemplate::new);
			smsTemplate.setTemplateId(templateId);
			smsTemplate.setMessage(request.getMessage().trim());
			smsTemplateRepository.save(smsTemplate);
		}
		case MaithilConstants.PUSH -> {
			PushTemplate pushTemplate = pushTemplateRepository.findById(templateId).orElseGet(PushTemplate::new);
			pushTemplate.setTemplateId(templateId);
			pushTemplate.setTitle(request.getTitle().trim());
			pushTemplate.setBody(request.getBody().trim());
			pushTemplate.setImageUrl(request.getImageUrl());
			pushTemplate.setDeepLink(request.getDeepLink());
			pushTemplateRepository.save(pushTemplate);
		}
		default -> throw new MaithilException(MaithilConstants.INVALID_REQUEST,
				"Unsupported notification channel: " + channel);
		}
	}

	private Pageable pageable(int page, int size, String sortBy, String direction) {
		int safePage = Math.max(page, 0);
		int safeSize = Math.min(Math.max(size, 1), 100);
		String safeSort = StringUtils.hasText(sortBy) ? sortBy : "createdAt";
		Sort sort = Sort.by("asc".equalsIgnoreCase(direction) ? Sort.Direction.ASC : Sort.Direction.DESC, safeSort);
		return PageRequest.of(safePage, safeSize, sort);
	}

	private Notification getRequiredNotification(UUID notificationId) {
		return notificationRepository.findById(notificationId)
				.orElseThrow(() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND, "Notification not found"));
	}

	private Specification<Notification> notificationSpec(String status, String channel, String query) {
		return (root, criteriaQuery, cb) -> {
			List<Predicate> predicates = new java.util.ArrayList<>();
			if (StringUtils.hasText(status) && !"ALL".equalsIgnoreCase(status)) {
				predicates.add(cb.equal(root.get("notificationStatus"), status.trim()));
			}
			if (StringUtils.hasText(channel) && !"ALL".equalsIgnoreCase(channel)) {
				predicates.add(cb.equal(root.get("channel"), channel.trim()));
			}
			if (StringUtils.hasText(query)) {
				String like = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
				predicates.add(cb.or(cb.like(cb.lower(root.get("notificationId").as(String.class)), like),
						cb.like(cb.lower(root.get("eventId").as(String.class)), like),
						cb.like(cb.lower(root.get("channel")), like),
						cb.like(cb.lower(root.get("notificationStatus")), like),
						cb.like(cb.lower(root.get("priority")), like)));
			}
			return cb.and(predicates.toArray(new Predicate[0]));
		};
	}

	private Specification<NotificationDelivery> deliverySpec(String status, String query) {
		return (root, criteriaQuery, cb) -> {
			List<Predicate> predicates = new java.util.ArrayList<>();
			if (StringUtils.hasText(status) && !"ALL".equalsIgnoreCase(status)) {
				predicates.add(cb.equal(root.get("status"), status.trim()));
			}
			if (StringUtils.hasText(query)) {
				String like = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
				predicates.add(cb.or(cb.like(cb.lower(root.get("deliveryId").as(String.class)), like),
						cb.like(cb.lower(root.get("notificationId").as(String.class)), like),
						cb.like(cb.lower(root.get("status")), like),
						cb.like(cb.lower(root.get("errorMessage")), like),
						cb.like(cb.lower(root.get("providerSuccessMessageId")), like)));
			}
			return cb.and(predicates.toArray(new Predicate[0]));
		};
	}

	private Specification<NotificationTemplate> templateSpec(String channel, Boolean active, String query) {
		return (root, criteriaQuery, cb) -> {
			List<Predicate> predicates = new java.util.ArrayList<>();
			if (StringUtils.hasText(channel) && !"ALL".equalsIgnoreCase(channel)) {
				predicates.add(cb.equal(root.get("channel"), channel.trim()));
			}
			if (active != null) {
				predicates.add(cb.equal(root.get("active"), active));
			}
			if (StringUtils.hasText(query)) {
				String like = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
				predicates.add(cb.or(cb.like(cb.lower(root.get("templateKey")), like),
						cb.like(cb.lower(root.get("channel")), like)));
			}
			return cb.and(predicates.toArray(new Predicate[0]));
		};
	}

	private NotificationAdminResponse toNotificationResponse(Notification notification, boolean includeDetails) {
		NotificationAdminResponse response = new NotificationAdminResponse();
		response.setNotificationId(notification.getNotificationId());
		response.setEventId(notification.getEventId());
		response.setChannel(notification.getChannel());
		response.setNotificationStatus(notification.getNotificationStatus());
		response.setPriority(notification.getPriority());
		response.setScheduledAt(notification.getScheduledAt());
		response.setSentAt(notification.getSentAt());
		response.setCreatedAt(notification.getCreatedAt());
		response.setUpdatedAt(notification.getUpdatedAt());

		String channel = notification.getChannel();
		if (MaithilConstants.EMAIL.equals(channel)) {
			emailNotificationRepository.findById(notification.getNotificationId()).ifPresent(email -> {
				response.setSubject(email.getSubject());
		response.setSenderEmail(defaultSenderEmail);
		response.setSenderName(defaultSenderName);
				if (includeDetails) {
					response.setHtmlBody(email.getHtmlBody());
					response.setTextBody(email.getTextBody());
				}
			});
		} else if (MaithilConstants.WHATSAPP.equals(channel)) {
			whatsappNotificationRepository.findById(notification.getNotificationId()).ifPresent(wa -> {
				response.setSubject(wa.getProviderTemplateName());
				if (includeDetails) {
					response.setTextBody(wa.getRenderedBody());
				}
			});
		} else if (MaithilConstants.SMS.equals(channel)) {
			smsNotificationRepository.findById(notification.getNotificationId()).ifPresent(sms -> {
				String msg = sms.getMessage();
				response.setSubject(msg != null && msg.length() > 120 ? msg.substring(0, 120) + "..." : msg);
				if (includeDetails) {
					response.setTextBody(msg);
				}
			});
		} else if (MaithilConstants.PUSH.equals(channel)) {
			pushNotificationRepository.findById(notification.getNotificationId()).ifPresent(push -> {
				response.setSubject(push.getTitle());
				if (includeDetails) {
					response.setTextBody(push.getBody());
				}
			});
		}

		response.setRecipients(recipientRepository.findByNotificationId(notification.getNotificationId()).stream()
				.map(this::toRecipientResponse)
				.toList());
		if (includeDetails) {
			response.setDeliveries(deliveryRepository.findByNotificationId(notification.getNotificationId()).stream()
					.toList());
			response.setDeliveries(deliveryRepository.findByNotificationId(notification.getNotificationId()).stream()
					.map(this::toDeliveryResponse)
					.toList());
		}

		return response;
	}

	private NotificationDeliveryAdminResponse toDeliveryResponse(NotificationDelivery delivery) {
		NotificationDeliveryAdminResponse response = new NotificationDeliveryAdminResponse();
		response.setDeliveryId(delivery.getDeliveryId());
		response.setNotificationId(delivery.getNotificationId());
		response.setProviderSuccessMessageId(delivery.getProviderSuccessMessageId());
		response.setStatus(delivery.getStatus());
		response.setAttemptCount(delivery.getAttemptCount());
		response.setMaxRetry(delivery.getMaxRetry());
		response.setNextRetryAt(delivery.getNextRetryAt());
		response.setLastAttemptedAt(delivery.getLastAttemptedAt());
		response.setProcessedAt(delivery.getProcessedAt());
		response.setErrorMessage(delivery.getErrorMessage());
		response.setCreatedAt(delivery.getCreatedAt());
		response.setLastWebhookEvent(delivery.getLastWebhookEvent());
		response.setDeliveredAt(delivery.getDeliveredAt());
		response.setOpenedAt(delivery.getOpenedAt());
		response.setOpenCount(delivery.getOpenCount());
		response.setClickedAt(delivery.getClickedAt());
		response.setClickCount(delivery.getClickCount());
		return response;
	}

	private NotificationRecipientResponse toRecipientResponse(NotificationRecipient recipient) {
		NotificationRecipientResponse response = new NotificationRecipientResponse();
		response.setRecipientId(recipient.getRecipientIdId());
		response.setNotificationId(recipient.getNotificationId());
		response.setRecipient(recipient.getRecipient());
		response.setRecipientType(recipient.getRecipientType());
		response.setRecipientStatus(recipient.getRecipientStatus());
		response.setCreatedAt(recipient.getCreatedAt());
		response.setUpdatedAt(recipient.getUpdatedAt());
		return response;
	}

	private NotificationTemplateAdminResponse toTemplateResponse(NotificationTemplate template) {
		NotificationTemplateAdminResponse response = new NotificationTemplateAdminResponse();
		response.setTemplateId(template.getId());
		response.setTemplateKey(template.getTemplateKey());
		response.setChannel(template.getChannel());
		response.setVersion(template.getVersion());
		response.setActive(template.getActive());
		response.setCreatedAt(template.getCreatedAt());
		response.setUpdatedAt(template.getUpdatedAt());

		String channel = template.getChannel();
		if (MaithilConstants.EMAIL.equals(channel)) {
			emailTemplateRepository.findById(template.getId())
					.ifPresent(emailTemplate -> copyEmailTemplate(response, emailTemplate));
		} else if (MaithilConstants.WHATSAPP.equals(channel)) {
			whatsappTemplateRepository.findById(template.getId()).ifPresent(wa -> {
				response.setProviderTemplateName(wa.getProviderTemplateName());
				response.setLanguageCode(wa.getLanguageCode());
				response.setBodyTemplate(wa.getBodyTemplate());
			});
		} else if (MaithilConstants.SMS.equals(channel)) {
			smsTemplateRepository.findById(template.getId()).ifPresent(sms -> response.setMessage(sms.getMessage()));
		} else if (MaithilConstants.PUSH.equals(channel)) {
			pushTemplateRepository.findById(template.getId()).ifPresent(push -> {
				response.setTitle(push.getTitle());
				response.setBody(push.getBody());
				response.setImageUrl(push.getImageUrl());
				response.setDeepLink(push.getDeepLink());
			});
		}
		return response;
	}

	private void copyEmailTemplate(NotificationTemplateAdminResponse response, EmailTemplate emailTemplate) {
		response.setSubject(emailTemplate.getSubject());
		response.setHtmlBody(emailTemplate.getHtmlBody());
		response.setTextBody(emailTemplate.getTextBody());
	}
}
