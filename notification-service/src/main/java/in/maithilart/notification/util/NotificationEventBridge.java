package in.maithilart.notification.util;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.context.provider.MicroserviceNameProvider;
import in.maithilart.common.dto.MaithilEventMessage;
import in.maithilart.common.event.publisher.MaithilEventPublisher;
import in.maithilart.notification.entity.NotificationSubscriptionPreference;

@Component
public class NotificationEventBridge {

    private static final Logger log = LoggerFactory.getLogger(NotificationEventBridge.class);

    private final MaithilEventPublisher eventPublisher;
    private final MicroserviceNameProvider microserviceNameProvider;

    public NotificationEventBridge(
            @Autowired(required = false) MaithilEventPublisher eventPublisher,
            MicroserviceNameProvider microserviceNameProvider) {
        this.eventPublisher = eventPublisher;
        this.microserviceNameProvider = microserviceNameProvider;
    }

    public void publishNewsletterSubscribed(NotificationSubscriptionPreference pref, String fullName) {
        if (eventPublisher == null || pref == null || pref.getPreferenceId() == null) {
            return;
        }
        try {
            String prefId = pref.getPreferenceId().toString();
            Map<String, Object> payload = new HashMap<>();
            payload.put("preferenceId", prefId);
            payload.put("email", pref.getEmail());
            payload.put("phoneNumber", pref.getPhoneNumber());
            payload.put("fullName", fullName != null && !fullName.isBlank() ? fullName : "Collector");
            payload.put("unsubscribeToken", pref.getUnsubscribeToken());

            Map<String, Object> metadata = new HashMap<>();
            metadata.put("IDEMPOTENCY-VALUE", "NEWS-" + Instant.now().toEpochMilli());
            metadata.put("correlationId", prefId);
            if (pref.getUserId() != null) {
                metadata.put("userId", pref.getUserId().toString());
            }

            MaithilEventMessage message = new MaithilEventMessage();
            message.setEventId(UUID.randomUUID().toString());
            message.setEventType(MaithilConstants.NEWSLETTER_SUBSCRIBED_EVENT);
            message.setEntityType(MaithilConstants.ENTITY_SUBSCRIPTION);
            message.setEntityId(prefId);
            message.setOccurredAt(Instant.now());
            message.setPublisher(microserviceNameProvider.getMicroservicename());
            message.setPayload(payload);
            message.setMetadata(metadata);
            message.setStatus(MaithilConstants.PENDING_DISPATCH);
            message.setCorrelationId(prefId);
            eventPublisher.publish(message);
        } catch (Exception ex) {
            log.warn("Failed publishing NEWSLETTER_SUBSCRIBED for email={}: {}",
                    pref.getEmail(), ex.getMessage());
        }
    }
}
