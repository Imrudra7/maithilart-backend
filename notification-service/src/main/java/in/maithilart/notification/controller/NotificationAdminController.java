package in.maithilart.notification.controller;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.notification.dto.NotificationAdminResponse;
import in.maithilart.notification.dto.NotificationDeliveryAdminResponse;
import in.maithilart.notification.dto.NotificationStatsResponse;
import in.maithilart.notification.dto.NotificationTemplateAdminResponse;
import in.maithilart.notification.dto.TemplateStatusUpdateRequest;
import in.maithilart.notification.dto.TemplateUpsertRequest;
import in.maithilart.notification.service.NotificationAdminService;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/notification/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class NotificationAdminController {

	private final NotificationAdminService notificationAdminService;

	public NotificationAdminController(NotificationAdminService notificationAdminService) {
		this.notificationAdminService = notificationAdminService;
	}

	@GetMapping("/notifications")
	public ResponseEntity<MaithilResponse<Page<NotificationAdminResponse>>> getNotifications(
			@RequestParam(required = false) String status,
			@RequestParam(required = false) String channel,
			@RequestParam(required = false) String query,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "25") int size,
			@RequestParam(defaultValue = "createdAt") String sortBy,
			@RequestParam(defaultValue = "desc") String direction) {
		return ResponseEntity.ok(MaithilResponse.success("NOTIFICATIONS_FETCHED",
				"Notifications fetched successfully",
				notificationAdminService.findNotifications(status, channel, query, page, size, sortBy, direction)));
	}

	@GetMapping("/notifications/{notificationId}")
	public ResponseEntity<MaithilResponse<NotificationAdminResponse>> getNotification(
			@PathVariable UUID notificationId) {
		return ResponseEntity.ok(MaithilResponse.success("NOTIFICATION_FETCHED",
				"Notification fetched successfully", notificationAdminService.getNotification(notificationId)));
	}

	@GetMapping("/deliveries")
	public ResponseEntity<MaithilResponse<Page<NotificationDeliveryAdminResponse>>> getDeliveries(
			@RequestParam(required = false) String status,
			@RequestParam(required = false) String query,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "25") int size,
			@RequestParam(defaultValue = "createdAt") String sortBy,
			@RequestParam(defaultValue = "desc") String direction) {
		return ResponseEntity.ok(MaithilResponse.success("NOTIFICATION_DELIVERIES_FETCHED",
				"Notification deliveries fetched successfully",
				notificationAdminService.findDeliveries(status, query, page, size, sortBy, direction)));
	}

	@PostMapping("/deliveries/{deliveryId}/retry")
	public ResponseEntity<MaithilResponse<NotificationDeliveryAdminResponse>> retryDelivery(
			@PathVariable UUID deliveryId) {
		return ResponseEntity.ok(MaithilResponse.success("NOTIFICATION_DELIVERY_RETRY_SCHEDULED",
				"Notification delivery retry scheduled successfully", notificationAdminService.retryDelivery(deliveryId)));
	}

	@GetMapping("/templates")
	public ResponseEntity<MaithilResponse<Page<NotificationTemplateAdminResponse>>> getTemplates(
			@RequestParam(required = false) String channel,
			@RequestParam(required = false) Boolean active,
			@RequestParam(required = false) String query,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "25") int size,
			@RequestParam(defaultValue = "createdAt") String sortBy,
			@RequestParam(defaultValue = "desc") String direction) {
		return ResponseEntity.ok(MaithilResponse.success("NOTIFICATION_TEMPLATES_FETCHED",
				"Notification templates fetched successfully",
				notificationAdminService.findTemplates(channel, active, query, page, size, sortBy, direction)));
	}

	@PatchMapping("/templates/{templateId}/status")
	public ResponseEntity<MaithilResponse<NotificationTemplateAdminResponse>> updateTemplateStatus(
			@PathVariable UUID templateId,
			@RequestBody TemplateStatusUpdateRequest request) {
		return ResponseEntity.ok(MaithilResponse.success("NOTIFICATION_TEMPLATE_STATUS_UPDATED",
				"Notification template status updated successfully",
				notificationAdminService.updateTemplateStatus(templateId, request.getActive())));
	}

	@PostMapping("/templates")
	public ResponseEntity<MaithilResponse<NotificationTemplateAdminResponse>> upsertTemplate(
			@Valid @RequestBody TemplateUpsertRequest request) {
		return ResponseEntity.ok(MaithilResponse.success("NOTIFICATION_TEMPLATE_SAVED",
				"Notification template saved successfully",
				notificationAdminService.upsertTemplate(request)));
	}

	@GetMapping("/stats")
	public ResponseEntity<MaithilResponse<NotificationStatsResponse>> getStats() {
		return ResponseEntity.ok(MaithilResponse.success("NOTIFICATION_STATS_FETCHED",
				"Notification stats fetched successfully", notificationAdminService.getStats()));
	}
}
