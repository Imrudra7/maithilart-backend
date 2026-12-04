package in.maithilart.notification.provider.push;

import in.maithilart.notification.dto.EmailProviderResult;
import in.maithilart.notification.dto.PushMessage;

public interface PushProvider {
    EmailProviderResult send(PushMessage message) throws Exception;
}
