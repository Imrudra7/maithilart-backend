package in.maithilart.notification.dispatcher;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import in.maithilart.notification.dto.EmailProviderResult;
import in.maithilart.notification.dto.WhatsappMessage;
import in.maithilart.notification.entity.Notification;
import in.maithilart.notification.entity.NotificationRecipient;
import in.maithilart.notification.entity.channel.WhatsappNotification;
import in.maithilart.notification.provider.whatsapp.WhatsappProvider;
import in.maithilart.notification.repository.NotificationRecipientRepository;
import in.maithilart.notification.repository.channel.WhatsappNotificationRepository;

@Service
public class WhatsappNotificationDispatcher {

    private final WhatsappNotificationRepository whatsappNotificationRepository;
    private final NotificationRecipientRepository recipientRepository;
    private final WhatsappProvider whatsappProvider;

    public WhatsappNotificationDispatcher(
            WhatsappNotificationRepository whatsappNotificationRepository,
            NotificationRecipientRepository recipientRepository,
            WhatsappProvider whatsappProvider) {
        this.whatsappNotificationRepository = whatsappNotificationRepository;
        this.recipientRepository = recipientRepository;
        this.whatsappProvider = whatsappProvider;
    }

    public EmailProviderResult dispatch(Notification notification) throws Exception {
        UUID notificationId = notification.getNotificationId();

        WhatsappNotification wa = whatsappNotificationRepository.findById(notificationId)
                .orElseThrow(() -> new IllegalArgumentException("WhatsApp notification not found: " + notificationId));

        List<NotificationRecipient> recipients = recipientRepository.findByNotificationId(notificationId);
        String to = recipients.stream()
                .map(NotificationRecipient::getRecipient)
                .filter(r -> r != null && !r.isBlank())
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No WhatsApp recipient found: " + notificationId));

        WhatsappMessage msg = new WhatsappMessage();
        msg.setTo(to);
        msg.setProviderTemplateName(wa.getProviderTemplateName());
        msg.setLanguageCode(wa.getLanguageCode());
        msg.setRenderedBody(wa.getRenderedBody());

        return whatsappProvider.send(msg);
    }
}
