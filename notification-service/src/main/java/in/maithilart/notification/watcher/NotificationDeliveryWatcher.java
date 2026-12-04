package in.maithilart.notification.watcher;

import java.util.List;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import in.maithilart.common.context.provider.MicroserviceNameProvider;
import in.maithilart.common.dto.NotificationDeliveryRecord;
import in.maithilart.common.event.poller.MaithilEventPoller;
import in.maithilart.common.event.util.Messenger;
import in.maithilart.notification.dto.EmailProviderResult;
import in.maithilart.notification.service.INotificationService;

@Service
public class NotificationDeliveryWatcher {

	private final MaithilEventPoller eventPoller;
	private final MicroserviceNameProvider microserviceNameProvider;
	private final Messenger messenger;
	private final INotificationService notificationService;

	public NotificationDeliveryWatcher(MaithilEventPoller eventPoller, Messenger messenger,
			MicroserviceNameProvider microserviceNameProvider, INotificationService notificationService) {
		this.eventPoller = eventPoller;
		this.microserviceNameProvider = microserviceNameProvider;
		this.messenger = messenger;

		this.notificationService = notificationService;
	}

	@Scheduled(fixedDelay = 5000)
	public void poll() {
		System.out.println(microserviceNameProvider.getMicroservicename() + " Delivery Watching 👀📭📬📫📥");
		List<NotificationDeliveryRecord> deliveries = eventPoller.pollPendingNotificationDeliveries(50);
		if (null != deliveries && !deliveries.isEmpty()) {
			System.out.println("💌✉️📧📨📩📤Notification Found: " + deliveries);
		}
		for (NotificationDeliveryRecord delivery : deliveries) {

			try {
				EmailProviderResult result = process(delivery);
				eventPoller.markNotificationDeliverySuccess(delivery.getDeliveryId(), result.getProviderMessageId());

			} catch (Exception ex) {
				eventPoller.markNotificationDeliveryFailed(delivery, ex.getMessage(), ex);
			}

		}
	}

	private EmailProviderResult process(NotificationDeliveryRecord delivery) throws Exception {

		return notificationService.handleNotifications(delivery);

	}
}
