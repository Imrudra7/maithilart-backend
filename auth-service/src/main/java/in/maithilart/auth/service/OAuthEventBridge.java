package in.maithilart.auth.service;

import in.maithilart.auth.dto.RegisterResponse;
import in.maithilart.common.annotation.PublishMaithilEvent;
import in.maithilart.common.constants.MaithilConstants;
import org.springframework.stereotype.Component;

@Component
public class OAuthEventBridge {

    @PublishMaithilEvent(
        eventType = MaithilConstants.USER_CREATED,
        entityType = "USER",
        entityIdField = "userId"
    )
    public RegisterResponse publishUserCreated(RegisterResponse response) {
        return response;
    }
}
