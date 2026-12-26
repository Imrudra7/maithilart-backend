package in.maithilart.cart.watcher;

import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;

import in.maithilart.common.event.wakeup.MaithilDeliveryWakeupEvent;
import org.springframework.stereotype.Service;

import in.maithilart.cart.service.ICartService;
import in.maithilart.common.concurrency.MaithilAsyncUtils;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.context.provider.MicroserviceNameProvider;
import in.maithilart.common.dto.DeliveryRecord;
import in.maithilart.common.event.poller.MaithilEventPoller;
import in.maithilart.common.event.util.Messenger;
import in.maithilart.common.exception.MaithilException;

@Service
public class CartWatcher {

	private final MaithilEventPoller eventPoller;
	private final MicroserviceNameProvider microserviceNameProvider;
	private final Messenger messenger;
	private final ICartService cartService;
	private final Executor internalIoExecutor;

	@Autowired
	public CartWatcher(MaithilEventPoller eventPoller, Messenger messenger,
			MicroserviceNameProvider microserviceNameProvider, ICartService cartService,
			@Qualifier("maithilInternalIoExecutor") Executor internalIoExecutor) {
		this.eventPoller = eventPoller;
		this.microserviceNameProvider = microserviceNameProvider;
		this.messenger = messenger;
		this.cartService = cartService;
		this.internalIoExecutor = internalIoExecutor != null ? internalIoExecutor : Runnable::run;
	}

	@EventListener
	public void onWakeup(MaithilDeliveryWakeupEvent ignored) {
		poll();
	}

	@Scheduled(fixedDelay = 30000)
	public synchronized void poll() {
		List<DeliveryRecord> deliveries = eventPoller
				.pollPendingDeliveries(microserviceNameProvider.getMicroservicename(), 50);
		if (deliveries == null || deliveries.isEmpty()) {
			return;
		}
		MaithilAsyncUtils.runKeyStriped(
				deliveries,
				d -> d.getEntityId() != null ? d.getEntityId().toString()
						: (d.getDeliveryId() != null ? d.getDeliveryId().toString() : "default"),
				delivery -> {
					try {
						process(delivery);
						eventPoller.markSuccess(delivery.getDeliveryId());
					} catch (Exception ex) {
						eventPoller.markFailed(delivery, ex.getMessage(), ex);
					}
				},
				internalIoExecutor,
				10000L);
	}

	private void process(DeliveryRecord delivery) {

		switch (delivery.getEventType()) {

		case MaithilConstants.PAYMENT_SUCCESS -> handlePaymentSuccess(delivery);

		case MaithilConstants.ORDER_CANCELLED -> handleOrderCancelled(delivery);

		case MaithilConstants.ORDER_CREATED -> handleOrderCreated(delivery);

		default -> throw new IllegalArgumentException("Unsupported Event : " + delivery.getEventType());
		}
	}

	private Object handleOrderCreated(DeliveryRecord delivery) {
		// TODO Auto-generated method stub
		return null;
	}

	private Object handleOrderCancelled(DeliveryRecord delivery) {
		// TODO Auto-generated method stub
		return null;
	}

	private void handlePaymentSuccess(DeliveryRecord delivery) {

		String payload = delivery.getPayload();

		Map<String, Object> data = messenger.unpack(payload);

		String userId = (String) data.get("userId");
		try {
			cartService.clearCart(userId);
		} catch (Exception e) {
			e.printStackTrace();
			throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.CART_CLEAR_FAIL_MESSAGE);

		}
		System.out.println("Cart with UserId:"+userId+" got cleared!!");
	}
}
