package in.maithilart.payment.watcher;

import java.util.List;
import java.util.Map;

import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;

import in.maithilart.common.event.wakeup.MaithilDeliveryWakeupEvent;
import org.springframework.stereotype.Service;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.context.provider.MicroserviceNameProvider;
import in.maithilart.common.dto.DeliveryRecord;
import in.maithilart.common.event.poller.MaithilEventPoller;
import in.maithilart.common.event.util.Messenger;

@Service
public class PaymentWatcher {

	private final MaithilEventPoller eventPoller;
	private final MicroserviceNameProvider microserviceNameProvider;
	private final Messenger messenger;

	public PaymentWatcher(MaithilEventPoller eventPoller, Messenger messenger,
			MicroserviceNameProvider microserviceNameProvider) {
		this.eventPoller = eventPoller;
		this.microserviceNameProvider = microserviceNameProvider;
		this.messenger = messenger;
	}

	@EventListener
	public void onWakeup(MaithilDeliveryWakeupEvent ignored) {
		poll();
	}

	@Scheduled(fixedDelay = 30000)
	public synchronized void poll() {
		System.out.println(microserviceNameProvider.getMicroservicename() + " Watching 👀⌚⌚⌚");
		List<DeliveryRecord> deliveries = eventPoller
				.pollPendingDeliveries(microserviceNameProvider.getMicroservicename(), 50);
		if (null != deliveries && !deliveries.isEmpty()) {
			System.out.println("👀👀👁️👁️Event Found: " + deliveries);
		}
		for (DeliveryRecord delivery : deliveries) {

			try {
				process(delivery);
				eventPoller.markSuccess(delivery.getDeliveryId());

			} catch (Exception ex) {
				eventPoller.markFailed(delivery, ex.getMessage(),ex);
			}

		}
	}

	private void process(DeliveryRecord delivery) {

		switch (delivery.getEventType()) {

		// case MaithilConstants.PAYMENT_SUCCESS -> handlePaymentSuccess(delivery);

		// case MaithilConstants.ORDER_CANCELLED -> handleOrderCancelled(delivery);

		// case MaithilConstants.ORDER_CREATED -> handleOrderCreated(delivery);

		default -> throw new IllegalArgumentException("Unsupported Event : " + delivery.getEventType());
		}
	}
}
