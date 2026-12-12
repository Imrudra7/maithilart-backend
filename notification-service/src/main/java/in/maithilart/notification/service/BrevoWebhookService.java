package in.maithilart.notification.service;

import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.exception.MaithilException;
import in.maithilart.notification.dto.BrevoWebhookResponse;
import in.maithilart.notification.entity.Notification;
import in.maithilart.notification.entity.NotificationDelivery;
import in.maithilart.notification.repository.NotificationDeliveryRepository;
import in.maithilart.notification.repository.NotificationRepository;

@Service
public class BrevoWebhookService {

	private static final String IGNORED = "IGNORED";
	private static final String UPDATED = "UPDATED";

	private final NotificationDeliveryRepository deliveryRepository;
	private final NotificationRepository notificationRepository;
	private final String webhookSecret;

	public BrevoWebhookService(NotificationDeliveryRepository deliveryRepository,
			NotificationRepository notificationRepository,
			@Value("${brevo.webhook.secret:${BREVO_WEBHOOK_SECRET:}}") String webhookSecret) {
		this.deliveryRepository = deliveryRepository;
		this.notificationRepository = notificationRepository;
		this.webhookSecret = webhookSecret;
	}

	public void verifySecret(String headerSecret, String querySecret) {
		if (!StringUtils.hasText(webhookSecret)) {
			throw new MaithilException("BREVO_WEBHOOK_NOT_CONFIGURED",
					"Brevo webhook secret is not configured.");
		}
		if (webhookSecret.equals(headerSecret) || webhookSecret.equals(querySecret)) {
			return;
		}
		throw new MaithilException("BREVO_WEBHOOK_UNAUTHORIZED", "Brevo webhook secret is invalid.");
	}

	@Transactional
	public BrevoWebhookResponse handle(Map<String, Object> payload) {
		String event = text(payload, "event");
		String email = text(payload, "email");
		String messageId = firstText(payload, "message-id", "messageId", "message_id", "message-id-header");

		if (!StringUtils.hasText(messageId)) {
			throw new MaithilException("BREVO_WEBHOOK_INVALID_PAYLOAD", "Brevo webhook message id is missing.");
		}

		Optional<NotificationDelivery> deliveryOptional =
				deliveryRepository.findTopByProviderSuccessMessageIdOrderByCreatedAtDesc(messageId);

		if (deliveryOptional.isEmpty()) {
			return response(event, messageId, email, IGNORED, null, null);
		}

		NotificationDelivery delivery = deliveryOptional.get();
		Notification notification = notificationRepository.findById(delivery.getNotificationId())
				.orElseThrow(() -> new MaithilException("NOTIFICATION_NOT_FOUND",
						"Notification not found for Brevo webhook delivery."));

		String normalizedEvent = normalize(event);
		String previousDeliveryStatus = delivery.getStatus();
		Instant now = Instant.now();

		if (isSuccessEvent(normalizedEvent)) {
			delivery.setStatus(MaithilConstants.SUCCESS);
			delivery.setErrorMessage(null);
			delivery.setProcessedAt(now);
			delivery.setLastWebhookEvent(normalizedEvent.toUpperCase());
			if ("delivered".equals(normalizedEvent) && delivery.getDeliveredAt() == null) {
				delivery.setDeliveredAt(now);
			} else if ("opened".equals(normalizedEvent) || "unique_opened".equals(normalizedEvent)
					|| "first_opening".equals(normalizedEvent)) {
				if (delivery.getDeliveredAt() == null) {
					delivery.setDeliveredAt(now);
				}
				if (delivery.getOpenedAt() == null) {
					delivery.setOpenedAt(now);
				}
				delivery.setOpenCount((delivery.getOpenCount() != null ? delivery.getOpenCount() : 0) + 1);
			} else if ("click".equals(normalizedEvent)) {
				if (delivery.getDeliveredAt() == null) {
					delivery.setDeliveredAt(now);
				}
				if (delivery.getOpenedAt() == null) {
					delivery.setOpenedAt(now);
				}
				if (delivery.getClickedAt() == null) {
					delivery.setClickedAt(now);
				}
				delivery.setClickCount((delivery.getClickCount() != null ? delivery.getClickCount() : 0) + 1);
			}
			notification.setNotificationStatus(MaithilConstants.PROCESSED_STATUS);
			if (notification.getSentAt() == null) {
				notification.setSentAt(now);
			}
		} else if (isFailureEvent(normalizedEvent)) {
			delivery.setStatus(MaithilConstants.FAILED_STATUS);
			delivery.setErrorMessage(buildErrorMessage(event, payload));
			delivery.setProcessedAt(now);
			delivery.setLastWebhookEvent(normalizedEvent.toUpperCase());
			notification.setNotificationStatus(MaithilConstants.FAILED_STATUS);
		} else {
			return response(event, messageId, email, IGNORED, delivery, notification);
		}

		deliveryRepository.save(delivery);
		notificationRepository.save(notification);

		BrevoWebhookResponse response = response(event, messageId, email, UPDATED, delivery, notification);
		response.setAction(previousDeliveryStatus + " -> " + delivery.getStatus());
		return response;
	}

	private BrevoWebhookResponse response(String event, String messageId, String email, String action,
			NotificationDelivery delivery, Notification notification) {
		BrevoWebhookResponse response = new BrevoWebhookResponse();
		response.setEvent(event);
		response.setMessageId(messageId);
		response.setEmail(email);
		response.setAction(action);
		if (delivery != null) {
			response.setDeliveryId(delivery.getDeliveryId());
			response.setNotificationId(delivery.getNotificationId());
			response.setDeliveryStatus(delivery.getStatus());
		}
		if (notification != null) {
			response.setNotificationStatus(notification.getNotificationStatus());
		}
		return response;
	}

	private String buildErrorMessage(String event, Map<String, Object> payload) {
		String reason = firstText(payload, "reason", "message", "error", "description");
		if (!StringUtils.hasText(reason)) {
			reason = "Brevo webhook marked email as " + event;
		}
		return reason;
	}

	private boolean isSuccessEvent(String event) {
		return "delivered".equals(event) || "opened".equals(event) || "unique_opened".equals(event)
				|| "proxy_open".equals(event) || "click".equals(event) || "request".equals(event);
	}

	private boolean isFailureEvent(String event) {
		return "hard_bounce".equals(event) || "soft_bounce".equals(event) || "blocked".equals(event)
				|| "spam".equals(event) || "invalid_email".equals(event) || "error".equals(event)
				|| "unsubscribed".equals(event);
	}

	private String normalize(String event) {
		if (!StringUtils.hasText(event)) {
			return "";
		}
		return event.trim().toLowerCase(Locale.ROOT);
	}

	private String firstText(Map<String, Object> payload, String... keys) {
		for (String key : keys) {
			String value = text(payload, key);
			if (StringUtils.hasText(value)) {
				return value;
			}
		}
		return null;
	}

	private String text(Map<String, Object> payload, String key) {
		Object value = payload.get(key);
		return value == null ? null : String.valueOf(value);
	}
}
