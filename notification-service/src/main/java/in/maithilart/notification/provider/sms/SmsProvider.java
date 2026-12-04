package in.maithilart.notification.provider.sms;

import in.maithilart.notification.dto.EmailProviderResult;
import in.maithilart.notification.dto.SmsMessage;

public interface SmsProvider {
    EmailProviderResult send(SmsMessage message) throws Exception;
}
