package in.maithilart.notification.service.impl;

import org.springframework.stereotype.Service;

import in.maithilart.common.dto.NotificationDeliveryRecord;
import in.maithilart.notification.dispatcher.NotificationDispatcher;
import in.maithilart.notification.dto.EmailProviderResult;
import in.maithilart.notification.entity.Notification;
import in.maithilart.notification.repository.NotificationDeliveryRepository;
import in.maithilart.notification.repository.NotificationRepository;
import in.maithilart.notification.service.INotificationService;
import in.maithilart.notification.service.TelegramAlertService;

@Service
public class NotificationService implements INotificationService {

	private final NotificationRepository notificationRepository;
	private final NotificationDispatcher dispatcher;
	private final TelegramAlertService telegramAlertService;


	public NotificationService(NotificationRepository notificationRepository, NotificationDispatcher dispatcher,
			TelegramAlertService telegramAlertService) {
		this.notificationRepository = notificationRepository;
		this.dispatcher = dispatcher;
		this.telegramAlertService = telegramAlertService;
	}

	@Override
	public EmailProviderResult handleNotifications(NotificationDeliveryRecord delivery) throws Exception {

		Notification notification = notificationRepository.findById(delivery.getNotificationId()).orElseThrow(
				() -> new IllegalArgumentException("Notification not found: " + delivery.getNotificationId()));

		System.out.println("Processing delivery: " + delivery.getDeliveryId() + " | Notification: "
				+ notification.getNotificationId() + " | Channel: " + notification.getChannel());
		
		EmailProviderResult result = dispatcher.dispatch(notification, delivery);
		telegramAlertService.notifyIfImportant(notification);
		return result;
		

	}

}
