package in.maithilart.notification.service;

import in.maithilart.common.dto.NotificationDeliveryRecord;
import in.maithilart.notification.dto.EmailProviderResult;

public interface INotificationService {

	EmailProviderResult handleNotifications(NotificationDeliveryRecord delivery) throws Exception;

	
}
