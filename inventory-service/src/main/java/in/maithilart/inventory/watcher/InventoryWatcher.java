package in.maithilart.inventory.watcher;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;

import in.maithilart.common.event.wakeup.MaithilDeliveryWakeupEvent;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import in.maithilart.common.concurrency.MaithilAsyncUtils;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.context.provider.MicroserviceNameProvider;
import in.maithilart.common.dto.DeliveryRecord;
import in.maithilart.common.event.poller.MaithilEventPoller;
import in.maithilart.common.event.util.JsonUtil;
import in.maithilart.common.event.util.Messenger;
import in.maithilart.common.exception.MaithilException;
import in.maithilart.inventory.client.dto.OrderItemResponse;
import in.maithilart.inventory.client.dto.ProductVariantResponse;
import in.maithilart.inventory.service.IInventoryService;

@Service
public class InventoryWatcher {

    private static final Logger log = LoggerFactory.getLogger(InventoryWatcher.class);

    private final MaithilEventPoller eventPoller;
    private final MicroserviceNameProvider microserviceNameProvider;
    private final Messenger messenger;
    private final IInventoryService inventoryService;
    private final Executor dbWorkerExecutor;

    public InventoryWatcher(
            MaithilEventPoller eventPoller,
            Messenger messenger,
            MicroserviceNameProvider microserviceNameProvider,
            IInventoryService inventoryService) {
        this(eventPoller, messenger, microserviceNameProvider, inventoryService, Runnable::run);
    }

    @Autowired
    public InventoryWatcher(
            MaithilEventPoller eventPoller,
            Messenger messenger,
            MicroserviceNameProvider microserviceNameProvider,
            IInventoryService inventoryService,
            @Qualifier("maithilDbReadExecutor") Executor dbWorkerExecutor) {
        this.eventPoller = eventPoller;
        this.microserviceNameProvider = microserviceNameProvider;
        this.messenger = messenger;
        this.inventoryService = inventoryService;
        this.dbWorkerExecutor = dbWorkerExecutor != null ? dbWorkerExecutor : Runnable::run;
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

        // Preserve strict per-entity ordering while processing independent entities concurrently
        MaithilAsyncUtils.runKeyStriped(deliveries, this::deliveryStripeKey, delivery -> {
            try {
                process(delivery);
                eventPoller.markSuccess(delivery.getDeliveryId());
            } catch (Exception ex) {
                log.error("InventoryWatcher failed deliveryId={} eventType={}: {}",
                        delivery.getDeliveryId(), delivery.getEventType(), ex.getMessage(), ex);
                eventPoller.markFailed(delivery, ex.getMessage(), ex);
            }
        }, dbWorkerExecutor, 10000L);
    }

    private String deliveryStripeKey(DeliveryRecord delivery) {
        if (delivery.getEntityId() != null) {
            return delivery.getEntityId().toString();
        }
        return delivery.getDeliveryId() != null ? delivery.getDeliveryId().toString() : "default";
    }

    private void process(DeliveryRecord delivery) {
        switch (delivery.getEventType()) {
            case MaithilConstants.PAYMENT_SUCCESS -> handlePaymentSuccess(delivery);
            case MaithilConstants.PAYMENT_FAILED -> {
                // Keep reservation during the 30m checkout window so user can retry or switch gateway;
                // ReleaseExpiredStockReservationsJob and CancelUnpaidPendingOrdersJob reclaim stale holds.
            }
            case MaithilConstants.PRODUCT_CREATED -> handleProductCreated(delivery);
            case MaithilConstants.PRODUCT_UPDATED -> handleProductUpdated(delivery);
            case MaithilConstants.PRODUCT_DELETED -> handleProductDeleted(delivery);
            case MaithilConstants.ORDER_CREATED_EVENT -> handleOrderCreated(delivery);
            case MaithilConstants.ORDER_STATUS_UPDATED_EVENT -> handleOrderStatusUpdated(delivery);
            case MaithilConstants.ORDER_CANCELLED_EVENT -> handleOrderCancelled(delivery);
            default -> throw new IllegalArgumentException("Unsupported Event : " + delivery.getEventType());
        }
    }

    @Transactional
    protected void handleOrderStatusUpdated(DeliveryRecord delivery) {
        Map<String, Object> data = messenger.unpack(delivery.getPayload());
        String status = extractStatus(data);
        List<OrderItemResponse> items = JsonUtil.convert(data.get("items"), List.class, OrderItemResponse.class);
        try {
            inventoryService.handleOrderStatusUpdated(resolveOrderId(data, delivery), status, items);
        } catch (Exception e) {
            throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.MSG_STOCK_UPDATE_FAILED, e);
        }
    }

    @Transactional
    protected void handleOrderCancelled(DeliveryRecord delivery) {
        Map<String, Object> data = messenger.unpack(delivery.getPayload());
        List<OrderItemResponse> items = JsonUtil.convert(data.get("items"), List.class, OrderItemResponse.class);
        try {
            inventoryService.handleOrderCancelled(resolveOrderId(data, delivery), items);
        } catch (Exception e) {
            throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.MSG_STOCK_UPDATE_FAILED, e);
        }
    }

    @Transactional
    protected void handleOrderCreated(DeliveryRecord delivery) {
        Map<String, Object> data = messenger.unpack(delivery.getPayload());
        List<OrderItemResponse> items = JsonUtil.convert(data.get("items"), List.class, OrderItemResponse.class);
        try {
            inventoryService.handleOrderCreated(resolveOrderId(data, delivery), items);
        } catch (Exception e) {
            throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.MSG_STOCK_UPDATE_FAILED, e);
        }
    }

    @Transactional
    protected void handleProductCreated(DeliveryRecord delivery) {
        Map<String, Object> data = messenger.unpack(delivery.getPayload());
        String productId = (String) data.get("id");
        List<ProductVariantResponse> variants =
                JsonUtil.convert(data.get("variants"), List.class, ProductVariantResponse.class);
        try {
            inventoryService.handleProductCreated(productId, variants);
        } catch (Exception e) {
            throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.MSG_STOCK_UPDATE_FAILED, e);
        }
    }

    @Transactional
    protected void handleProductUpdated(DeliveryRecord delivery) {
        Map<String, Object> data = messenger.unpack(delivery.getPayload());
        String productId = (String) data.get("id");
        List<ProductVariantResponse> variants =
                JsonUtil.convert(data.get("variants"), List.class, ProductVariantResponse.class);
        try {
            inventoryService.handleProductUpdated(productId, variants);
        } catch (Exception e) {
            throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.MSG_STOCK_UPDATE_FAILED, e);
        }
    }

    @Transactional
    protected void handleProductDeleted(DeliveryRecord delivery) {
        Map<String, Object> data = messenger.unpack(delivery.getPayload());
        UUID productId = parseUuid(data.get("id"));
        if (productId == null) {
            productId = parseUuid(delivery.getEntityId());
        }
        try {
            inventoryService.handleProductDeleted(productId);
        } catch (Exception e) {
            throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.MSG_STOCK_UPDATE_FAILED, e);
        }
    }

    @Transactional
    protected void handlePaymentSuccess(DeliveryRecord delivery) {
        Map<String, Object> data = messenger.unpack(delivery.getPayload());
        String orderId = (String) data.get("orderId");
        try {
            inventoryService.handlePaymentSuccess(UUID.fromString(orderId));
        } catch (Exception e) {
            throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.MSG_STOCK_UPDATE_FAILED, e);
        }
    }

    private String extractStatus(Map<String, Object> data) {
        if (data == null) {
            return null;
        }
        Object raw = data.containsKey("status") ? data.get("status") : data.get("orderStatus");
        return raw != null ? String.valueOf(raw) : null;
    }

    private UUID resolveOrderId(Map<String, Object> data, DeliveryRecord delivery) {
        UUID orderId = parseUuid(data.get("orderId"));
        if (orderId != null) {
            return orderId;
        }
        orderId = parseUuid(data.get("id"));
        if (orderId != null) {
            return orderId;
        }
        return parseUuid(delivery.getEntityId());
    }

    private UUID parseUuid(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return UUID.fromString(String.valueOf(value));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
