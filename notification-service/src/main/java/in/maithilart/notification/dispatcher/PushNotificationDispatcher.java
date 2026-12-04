package in.maithilart.notification.dispatcher;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import in.maithilart.notification.dto.EmailProviderResult;
import in.maithilart.notification.dto.PushMessage;
import in.maithilart.notification.entity.Notification;
import in.maithilart.notification.entity.NotificationRecipient;
import in.maithilart.notification.entity.channel.PushNotification;
import in.maithilart.notification.provider.push.PushProvider;
import in.maithilart.notification.repository.NotificationRecipientRepository;
import in.maithilart.notification.repository.channel.PushNotificationRepository;

@Service
public class PushNotificationDispatcher {

    private final PushNotificationRepository pushNotificationRepository;
    private final NotificationRecipientRepository recipientRepository;
    private final PushProvider pushProvider;

    public PushNotificationDispatcher(
            PushNotificationRepository pushNotificationRepository,
            NotificationRecipientRepository recipientRepository,
            PushProvider pushProvider) {
        this.pushNotificationRepository = pushNotificationRepository;
        this.recipientRepository = recipientRepository;
        this.pushProvider = pushProvider;
    }

    public EmailProviderResult dispatch(Notification notification) throws Exception {
        UUID notificationId = notification.getNotificationId();

        PushNotification push = pushNotificationRepository.findById(notificationId)
                .orElseThrow(() -> new IllegalArgumentException("Push notification not found: " + notificationId));

        List<NotificationRecipient> recipients = recipientRepository.findByNotificationId(notificationId);
        String target = recipients.stream()
                .map(NotificationRecipient::getRecipient)
                .filter(r -> r != null && !r.isBlank())
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No Push target found: " + notificationId));

        PushMessage msg = new PushMessage();
        msg.setTarget(target);
        msg.setTitle(push.getTitle());
        msg.setBody(push.getBody());
        msg.setImageUrl(push.getImageUrl());
        msg.setDeepLink(push.getDeepLink());

        return pushProvider.send(msg);
    }
}
