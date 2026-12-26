package in.maithilart.cart.watcher;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

	private static final Logger log = LoggerFactory.getLogger(CartWatcher.class);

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

		case MaithilConstants.PAYMENT_SUCCESS -> clearCartForConfirmedEvent(delivery);

		case MaithilConstants.ORDER_STATUS_UPDATED_EVENT -> handleOrderStatusUpdated(delivery);

		case MaithilConstants.ORDER_CANCELLED -> {
			// Cart remains preserved on order cancellation so user can retry checkout
		}

		case MaithilConstants.ORDER_CREATED -> {
			// Cart is cleared only upon payment/COD confirmation, not on pending order creation
		}

		default -> throw new IllegalArgumentException("Unsupported Event : " + delivery.getEventType());
		}
	}

	private void handleOrderStatusUpdated(DeliveryRecord delivery) {
		Map<String, Object> data = unpackMap(delivery.getPayload());
		Object statusObj = data != null ? data.get("status") : null;
		String status = statusObj != null ? statusObj.toString().trim().toUpperCase() : "";
		if (!String.valueOf(MaithilConstants.ORDER_CONFIRMED).equalsIgnoreCase(status)) {
			return;
		}
		clearCartWithData(delivery, data);
	}

	private void clearCartForConfirmedEvent(DeliveryRecord delivery) {
		Map<String, Object> data = unpackMap(delivery.getPayload());
		clearCartWithData(delivery, data);
	}

	private void clearCartWithData(DeliveryRecord delivery, Map<String, Object> data) {
		String userId = extractUserId(data, delivery);
		if (userId == null || userId.isBlank()) {
			log.warn("Skipping async cart clear for deliveryId={} eventType={}: missing userId",
					delivery.getDeliveryId(), delivery.getEventType());
			return;
		}

		Instant cutoff = extractCutoff(data, delivery);
		try {
			cartService.clearCartBefore(userId, cutoff);
			log.info("Async cart cleared for userId={} via eventType={} (cutoff={})",
					userId, delivery.getEventType(), cutoff);
		} catch (Exception ex) {
			log.error("Async cart clear failed for userId={} eventType={}: {}",
					userId, delivery.getEventType(), ex.getMessage(), ex);
			throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.CART_CLEAR_FAIL_MESSAGE);
		}
	}

	private String extractUserId(Map<String, Object> data, DeliveryRecord delivery) {
		Object raw = data != null ? data.get("userId") : null;
		if (raw != null && !raw.toString().isBlank()) {
			return raw.toString().trim();
		}
		Map<String, Object> meta = unpackMap(delivery.getMetadata());
		Object metaUser = meta != null ? meta.get("userId") : null;
		return metaUser != null && !metaUser.toString().isBlank() ? metaUser.toString().trim() : null;
	}

	private Instant extractCutoff(Map<String, Object> data, DeliveryRecord delivery) {
		if (data != null) {
			Instant parsed = parseInstant(data.get("updatedAt"));
			if (parsed != null) {
				return parsed;
			}
			parsed = parseInstant(data.get("createdAt"));
			if (parsed != null) {
				return parsed;
			}
		}
		return delivery.getCreatedAt();
	}

	private Instant parseInstant(Object value) {
		if (value == null) {
			return null;
		}
		if (value instanceof Instant instant) {
			return instant;
		}
		try {
			return Instant.parse(value.toString().trim());
		} catch (Exception ignored) {
			return null;
		}
	}

	private Map<String, Object> unpackMap(String json) {
		if (json == null || json.isBlank()) {
			return null;
		}
		try {
			return messenger.unpack(json);
		} catch (Exception ex) {
			log.debug("Could not unpack JSON map: {}", ex.getMessage());
			return null;
		}
	}
}
