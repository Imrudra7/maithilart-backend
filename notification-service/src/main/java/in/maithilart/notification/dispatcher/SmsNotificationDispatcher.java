package in.maithilart.notification.dispatcher;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import in.maithilart.notification.dto.EmailProviderResult;
import in.maithilart.notification.dto.SmsMessage;
import in.maithilart.notification.entity.Notification;
import in.maithilart.notification.entity.NotificationRecipient;
import in.maithilart.notification.entity.channel.SmsNotification;
import in.maithilart.notification.provider.sms.SmsProvider;
import in.maithilart.notification.repository.NotificationRecipientRepository;
import in.maithilart.notification.repository.channel.SmsNotificationRepository;

@Service
public class SmsNotificationDispatcher {

    private final SmsNotificationRepository smsNotificationRepository;
    private final NotificationRecipientRepository recipientRepository;
    private final SmsProvider smsProvider;

    public SmsNotificationDispatcher(
            SmsNotificationRepository smsNotificationRepository,
            NotificationRecipientRepository recipientRepository,
            SmsProvider smsProvider) {
        this.smsNotificationRepository = smsNotificationRepository;
        this.recipientRepository = recipientRepository;
        this.smsProvider = smsProvider;
    }

    public EmailProviderResult dispatch(Notification notification) throws Exception {
        UUID notificationId = notification.getNotificationId();

        SmsNotification sms = smsNotificationRepository.findById(notificationId)
                .orElseThrow(() -> new IllegalArgumentException("SMS notification not found: " + notificationId));

        List<NotificationRecipient> recipients = recipientRepository.findByNotificationId(notificationId);
        String to = recipients.stream()
                .map(NotificationRecipient::getRecipient)
                .filter(r -> r != null && !r.isBlank())
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No SMS recipient found: " + notificationId));

        SmsMessage msg = new SmsMessage();
        msg.setTo(to);
        msg.setMessage(sms.getMessage());

        return smsProvider.send(msg);
    }
}
