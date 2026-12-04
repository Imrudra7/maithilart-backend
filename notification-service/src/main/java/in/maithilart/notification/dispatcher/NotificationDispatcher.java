package in.maithilart.notification.dispatcher;

import org.springframework.stereotype.Service;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.dto.NotificationDeliveryRecord;
import in.maithilart.notification.dto.EmailProviderResult;
import in.maithilart.notification.entity.Notification;

@Service
public class NotificationDispatcher {

    private final EmailNotificationDispatcher emailNotificationDispatcher;
    private final WhatsappNotificationDispatcher whatsappNotificationDispatcher;
    private final SmsNotificationDispatcher smsNotificationDispatcher;
    private final PushNotificationDispatcher pushNotificationDispatcher;

    public NotificationDispatcher(
            EmailNotificationDispatcher emailNotificationDispatcher,
            WhatsappNotificationDispatcher whatsappNotificationDispatcher,
            SmsNotificationDispatcher smsNotificationDispatcher,
            PushNotificationDispatcher pushNotificationDispatcher) {
        this.emailNotificationDispatcher = emailNotificationDispatcher;
        this.whatsappNotificationDispatcher = whatsappNotificationDispatcher;
        this.smsNotificationDispatcher = smsNotificationDispatcher;
        this.pushNotificationDispatcher = pushNotificationDispatcher;
    }

    public EmailProviderResult dispatch(Notification notification, NotificationDeliveryRecord delivery)
            throws Exception {

        return switch (notification.getChannel()) {
            case MaithilConstants.EMAIL -> emailNotificationDispatcher.dispatch(notification);
            case MaithilConstants.WHATSAPP -> whatsappNotificationDispatcher.dispatch(notification);
            case MaithilConstants.SMS -> smsNotificationDispatcher.dispatch(notification);
            case MaithilConstants.PUSH -> pushNotificationDispatcher.dispatch(notification);
            default -> throw new IllegalArgumentException(
                    "Unsupported notification channel: " + notification.getChannel());
        };
    }
}
