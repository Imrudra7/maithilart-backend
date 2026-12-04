package in.maithilart.notification.provider.whatsapp;

import in.maithilart.notification.dto.EmailProviderResult;
import in.maithilart.notification.dto.WhatsappMessage;

public interface WhatsappProvider {
    EmailProviderResult send(WhatsappMessage message) throws Exception;
}
