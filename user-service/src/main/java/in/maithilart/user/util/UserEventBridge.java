package in.maithilart.user.util;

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
import in.maithilart.user.dto.UserProfileResponse;

@Component
public class UserEventBridge {

    private static final Logger log = LoggerFactory.getLogger(UserEventBridge.class);

    private final MaithilEventPublisher eventPublisher;
    private final MicroserviceNameProvider microserviceNameProvider;

    public UserEventBridge(
            @Autowired(required = false) MaithilEventPublisher eventPublisher,
            MicroserviceNameProvider microserviceNameProvider) {
        this.eventPublisher = eventPublisher;
        this.microserviceNameProvider = microserviceNameProvider;
    }

    public void publishProfileUpdated(UserProfileResponse profile) {
        if (eventPublisher == null || profile == null || profile.getId() == null) {
            return;
        }
        try {
            String userId = profile.getId().toString();
            Map<String, Object> metadata = new HashMap<>();
            metadata.put("IDEMPOTENCY-VALUE", "PROF-" + Instant.now().toEpochMilli());
            metadata.put("userId", userId);
            metadata.put("correlationId", userId);
            if (profile.getEmail() != null) {
                metadata.put("email", profile.getEmail());
            }
            if (profile.getFullName() != null) {
                metadata.put("fullName", profile.getFullName());
            }

            MaithilEventMessage message = new MaithilEventMessage();
            message.setEventId(UUID.randomUUID().toString());
            message.setEventType(MaithilConstants.USER_PROFILE_UPDATED_EVENT);
            message.setEntityType(MaithilConstants.ENTITY_USER);
            message.setEntityId(userId);
            message.setOccurredAt(Instant.now());
            message.setPublisher(microserviceNameProvider.getMicroservicename());
            message.setPayload(profile);
            message.setMetadata(metadata);
            message.setStatus(MaithilConstants.PENDING_DISPATCH);
            message.setCorrelationId(userId);
            eventPublisher.publish(message);
        } catch (Exception ex) {
            log.warn("Failed publishing USER_PROFILE_UPDATED for userId={}: {}", profile.getId(), ex.getMessage());
        }
    }
}
