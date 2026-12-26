package in.maithilart.notification.watcher;

import java.util.List;
import java.util.concurrent.Executor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;

import in.maithilart.common.event.wakeup.MaithilDeliveryWakeupEvent;
import org.springframework.stereotype.Service;

import in.maithilart.common.concurrency.MaithilAsyncUtils;
import in.maithilart.common.context.provider.MicroserviceNameProvider;
import in.maithilart.common.dto.NotificationDeliveryRecord;
import in.maithilart.common.event.poller.MaithilEventPoller;
import in.maithilart.notification.dto.EmailProviderResult;
import in.maithilart.notification.service.INotificationService;

@Service
public class NotificationDeliveryWatcher {

	private static final Logger log = LoggerFactory.getLogger(NotificationDeliveryWatcher.class);

	private final MaithilEventPoller eventPoller;
	private final MicroserviceNameProvider microserviceNameProvider;
	private final INotificationService notificationService;
	private final Executor httpIoExecutor;

	@Autowired
	public NotificationDeliveryWatcher(
			MaithilEventPoller eventPoller,
			MicroserviceNameProvider microserviceNameProvider,
			INotificationService notificationService,
			@Qualifier("maithilHttpIoExecutor") Executor httpIoExecutor) {
		this.eventPoller = eventPoller;
		this.microserviceNameProvider = microserviceNameProvider;
		this.notificationService = notificationService;
		this.httpIoExecutor = httpIoExecutor != null ? httpIoExecutor : Runnable::run;
	}

	@EventListener
	public void onWakeup(MaithilDeliveryWakeupEvent ignored) {
		poll();
	}

	@Scheduled(fixedDelay = 30000)
	public synchronized void poll() {
		List<NotificationDeliveryRecord> deliveries = eventPoller.pollPendingNotificationDeliveries(50);
		if (deliveries == null || deliveries.isEmpty()) {
			return;
		}
		log.info("Dispatching {} notification deliveries concurrently for {}",
				deliveries.size(), microserviceNameProvider.getMicroservicename());

		MaithilAsyncUtils.fanOutCollect(deliveries, delivery -> {
			try {
				EmailProviderResult result = process(delivery);
				eventPoller.markNotificationDeliverySuccess(delivery.getDeliveryId(), result.getProviderMessageId());
			} catch (Exception ex) {
				eventPoller.markNotificationDeliveryFailed(delivery, ex.getMessage(), ex);
			}
			return null;
		}, httpIoExecutor, 20000L);
	}

	private EmailProviderResult process(NotificationDeliveryRecord delivery) throws Exception {

		return notificationService.handleNotifications(delivery);

	}
}
