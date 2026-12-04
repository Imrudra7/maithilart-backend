package in.maithilart.maithileventbus.controller;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.maithileventbus.dto.EventDeliveryResponse;
import in.maithilart.maithileventbus.dto.EventManagementSummaryResponse;
import in.maithilart.maithileventbus.dto.EventResponse;
import in.maithilart.maithileventbus.dto.EventStatsResponse;
import in.maithilart.maithileventbus.dto.EventStatusUpdateRequest;
import in.maithilart.maithileventbus.dto.EventSubscriptionResponse;
import in.maithilart.maithileventbus.dto.SubscriptionStatusUpdateRequest;
import in.maithilart.maithileventbus.dto.SubscriptionUpsertRequest;
import jakarta.validation.Valid;
import in.maithilart.maithileventbus.service.EventAdminService;

@RestController
@RequestMapping("/eventbus/api/admin")
public class EventAdminController {

	private final EventAdminService eventAdminService;

	public EventAdminController(EventAdminService eventAdminService) {
		this.eventAdminService = eventAdminService;
	}

	@GetMapping("/events")
	public ResponseEntity<MaithilResponse<Page<EventResponse>>> getEvents(
			@RequestParam(required = false) String status,
			@RequestParam(required = false) String eventType,
			@RequestParam(required = false) String entityType,
			@RequestParam(required = false) String publisher,
			@RequestParam(required = false) String query,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "25") int size,
			@RequestParam(defaultValue = "createdAt") String sortBy,
			@RequestParam(defaultValue = "desc") String direction) {
		return ResponseEntity.ok(MaithilResponse.success("EVENTS_FETCHED", "Events fetched successfully",
				eventAdminService.findEvents(status, eventType, entityType, publisher, query, page, size, sortBy,
						direction)));
	}

	@GetMapping("/events/live")
	public ResponseEntity<MaithilResponse<java.util.List<EventResponse>>> getLiveFeed(
			@RequestParam(defaultValue = "10") int limit) {
		return ResponseEntity.ok(MaithilResponse.success("EVENT_FEED_FETCHED", "Event feed fetched successfully",
				eventAdminService.getLiveFeed(limit)));
	}

	@GetMapping("/events/stats")
	public ResponseEntity<MaithilResponse<EventStatsResponse>> getStats() {
		return ResponseEntity.ok(MaithilResponse.success("EVENT_STATS_FETCHED", "Event stats fetched successfully",
				eventAdminService.getStats()));
	}

	@GetMapping("/events/summary")
	public ResponseEntity<MaithilResponse<EventManagementSummaryResponse>> getManagementSummary() {
		return ResponseEntity.ok(MaithilResponse.success("EVENT_SUMMARY_FETCHED",
				"Event management summary fetched successfully", eventAdminService.getManagementSummary()));
	}

	@GetMapping("/deliveries")
	public ResponseEntity<MaithilResponse<Page<EventDeliveryResponse>>> getDeliveries(
			@RequestParam(required = false) String status,
			@RequestParam(required = false) String subscriberName,
			@RequestParam(required = false) String eventType,
			@RequestParam(required = false) String query,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "25") int size,
			@RequestParam(defaultValue = "createdAt") String sortBy,
			@RequestParam(defaultValue = "desc") String direction) {
		return ResponseEntity.ok(MaithilResponse.success("DELIVERIES_FETCHED", "Deliveries fetched successfully",
				eventAdminService.findDeliveries(status, subscriberName, eventType, query, page, size, sortBy,
						direction)));
	}

	@GetMapping("/subscriptions")
	public ResponseEntity<MaithilResponse<java.util.List<EventSubscriptionResponse>>> getSubscriptions() {
		return ResponseEntity.ok(MaithilResponse.success("SUBSCRIPTIONS_FETCHED",
				"Subscriptions fetched successfully", eventAdminService.getSubscriptions()));
	}

	@GetMapping("/events/{eventId}")
	public ResponseEntity<MaithilResponse<EventResponse>> getEvent(@PathVariable UUID eventId) {
		return ResponseEntity.ok(MaithilResponse.success("EVENT_FETCHED", "Event fetched successfully",
				eventAdminService.getEvent(eventId)));
	}

	@PostMapping("/events/{eventId}/replay")
	public ResponseEntity<MaithilResponse<EventResponse>> replayEvent(@PathVariable UUID eventId) {
		return ResponseEntity.ok(MaithilResponse.success("EVENT_REPLAY_CREATED", "Event replay created successfully",
				eventAdminService.replayEvent(eventId)));
	}

	@PatchMapping("/events/{eventId}/status")
	public ResponseEntity<MaithilResponse<EventResponse>> updateStatus(@PathVariable UUID eventId,
			@RequestBody EventStatusUpdateRequest request) {
		return ResponseEntity.ok(MaithilResponse.success("EVENT_STATUS_UPDATED", "Event status updated successfully",
				eventAdminService.updateEventStatus(eventId, request.getStatus())));
	}

	@PostMapping("/deliveries/{deliveryId}/retry")
	public ResponseEntity<MaithilResponse<EventDeliveryResponse>> retryDelivery(@PathVariable UUID deliveryId) {
		return ResponseEntity.ok(MaithilResponse.success("DELIVERY_RETRY_SCHEDULED",
				"Delivery retry scheduled successfully", eventAdminService.retryDelivery(deliveryId)));
	}

	@PostMapping("/subscriptions")
	public ResponseEntity<MaithilResponse<EventSubscriptionResponse>> upsertSubscription(
			@Valid @RequestBody SubscriptionUpsertRequest request) {
		return ResponseEntity.ok(MaithilResponse.success("SUBSCRIPTION_SAVED",
				"Subscription saved successfully",
				eventAdminService.upsertSubscription(request)));
	}

	@PatchMapping("/subscriptions/{subscriptionId}")
	public ResponseEntity<MaithilResponse<EventSubscriptionResponse>> updateSubscriptionStatus(
			@PathVariable UUID subscriptionId,
			@RequestBody SubscriptionStatusUpdateRequest request) {
		return ResponseEntity.ok(MaithilResponse.success("SUBSCRIPTION_STATUS_UPDATED",
				"Subscription status updated successfully",
				eventAdminService.updateSubscriptionStatus(subscriptionId, request.getActive())));
	}
}
