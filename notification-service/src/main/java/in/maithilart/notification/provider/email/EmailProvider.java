package in.maithilart.notification.provider.email;

import in.maithilart.notification.dto.EmailMessage;
import in.maithilart.notification.dto.EmailProviderResult;

public interface EmailProvider {

    EmailProviderResult send(EmailMessage email) throws Exception;
}