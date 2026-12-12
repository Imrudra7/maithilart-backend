package in.maithilart.auth.service;

import in.maithilart.auth.dto.PasswordResetEventPayload;
import in.maithilart.common.annotation.PublishMaithilEvent;
import in.maithilart.common.constants.MaithilConstants;
import org.springframework.stereotype.Component;

/**
 * Separate Spring bean so @PublishMaithilEvent AOP proxy reliably intercepts
 * password-reset events and writes them into the communicator outbox.
 */
@Component
public class PasswordResetEventBridge {

    @PublishMaithilEvent(
        eventType = MaithilConstants.PASSWORD_RESET_REQUESTED,
        entityType = "USER",
        entityIdField = "userId"
    )
    public PasswordResetEventPayload publishPasswordResetRequested(PasswordResetEventPayload payload) {
        return payload;
    }
}
