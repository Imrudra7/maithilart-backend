package in.maithilart.order.util;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.context.provider.MicroserviceNameProvider;
import in.maithilart.common.dto.MaithilEventMessage;
import in.maithilart.common.event.publisher.MaithilEventPublisher;
import in.maithilart.order.dto.OrderResponse;
import in.maithilart.order.entity.Order;

@Component
public class OrderEventBridge {

    private static final Logger log = LoggerFactory.getLogger(OrderEventBridge.class);

    private final MaithilEventPublisher eventPublisher;
    private final MicroserviceNameProvider microserviceNameProvider;

    public OrderEventBridge(
            @Autowired(required = false) MaithilEventPublisher eventPublisher,
            MicroserviceNameProvider microserviceNameProvider) {
        this.eventPublisher = eventPublisher;
        this.microserviceNameProvider = microserviceNameProvider;
    }

    public void publishOrderCreated(OrderResponse orderResponse, Order order, Map<String, Object> extraMetadata) {
        if (eventPublisher == null || orderResponse == null || orderResponse.getOrderId() == null) {
            return;
        }
        try {
            String orderId = orderResponse.getOrderId().toString();
            Map<String, Object> metadata = new HashMap<>();
            if (extraMetadata != null) {
                metadata.putAll(extraMetadata);
            }
            metadata.put("IDEMPOTENCY-VALUE", order != null && order.getStatus() != null
                    ? order.getStatus()
                    : MaithilConstants.ORDER_PAYMENT_PENDING);
            metadata.put("correlationId", orderId);
            if (order != null && order.getUserId() != null) {
                metadata.put("userId", order.getUserId().toString());
            }

            MaithilEventMessage msg = new MaithilEventMessage();
            msg.setEventId(UUID.randomUUID().toString());
            msg.setEventType(MaithilConstants.ORDER_CREATED_EVENT);
            msg.setEntityType(MaithilConstants.ENTITY_ORDER);
            msg.setEntityId(orderId);
            msg.setOccurredAt(Instant.now());
            msg.setPublisher(microserviceNameProvider.getMicroservicename());
            msg.setPayload(orderResponse);
            msg.setMetadata(metadata);
            msg.setStatus(MaithilConstants.PENDING_DISPATCH);
            msg.setCorrelationId(orderId);
            eventPublisher.publish(msg);
        } catch (Exception ex) {
            log.warn("Failed publishing ORDER_CREATED for orderId={}: {}",
                    orderResponse.getOrderId(), ex.getMessage());
        }
    }

    public void publishOrderStatusUpdated(OrderResponse orderResponse, Order order, Map<String, Object> extraMetadata) {
        if (eventPublisher == null || orderResponse == null || orderResponse.getOrderId() == null) {
            return;
        }
        try {
            String orderId = orderResponse.getOrderId().toString();
            String status = order != null && order.getStatus() != null
                    ? order.getStatus()
                    : orderResponse.getStatus();
            Map<String, Object> metadata = new HashMap<>();
            if (extraMetadata != null) {
                metadata.putAll(extraMetadata);
            }
            metadata.put("IDEMPOTENCY-VALUE", status + "-" + Instant.now().toEpochMilli());
            metadata.put("correlationId", orderId);
            if (order != null && order.getUserId() != null) {
                metadata.put("userId", order.getUserId().toString());
            }

            MaithilEventMessage msg = new MaithilEventMessage();
            msg.setEventId(UUID.randomUUID().toString());
            msg.setEventType(MaithilConstants.ORDER_STATUS_UPDATED_EVENT);
            msg.setEntityType(MaithilConstants.ENTITY_ORDER);
            msg.setEntityId(orderId);
            msg.setOccurredAt(Instant.now());
            msg.setPublisher(microserviceNameProvider.getMicroservicename());
            msg.setPayload(orderResponse);
            msg.setMetadata(metadata);
            msg.setStatus(MaithilConstants.PENDING_DISPATCH);
            msg.setCorrelationId(orderId);
            eventPublisher.publish(msg);
        } catch (Exception ex) {
            log.warn("Failed publishing ORDER_STATUS_UPDATED for orderId={}: {}",
                    orderResponse.getOrderId(), ex.getMessage());
        }
    }

    public void publishOrderCancelled(Order order, String reason) {
        if (eventPublisher == null || order == null || order.getId() == null) {
            return;
        }
        try {
            String orderId = order.getId().toString();
            Map<String, Object> payload = new HashMap<>();
            payload.put("orderId", orderId);
            payload.put("status", order.getStatus());
            payload.put("toPay", order.getTotalAmount());
            payload.put("reason", reason);

            Map<String, Object> metadata = new HashMap<>();
            metadata.put("IDEMPOTENCY-VALUE",
                    "BATCH-" + Instant.now().toEpochMilli() + "-" + UUID.randomUUID().toString().substring(0, 8));
            metadata.put("correlationId", orderId);
            if (order.getUserId() != null) {
                metadata.put("userId", order.getUserId().toString());
            }

            MaithilEventMessage msg = new MaithilEventMessage();
            msg.setEventId(UUID.randomUUID().toString());
            msg.setEventType(MaithilConstants.ORDER_CANCELLED_EVENT);
            msg.setEntityType(MaithilConstants.ENTITY_ORDER);
            msg.setEntityId(orderId);
            msg.setOccurredAt(Instant.now());
            msg.setPublisher(microserviceNameProvider.getMicroservicename());
            msg.setPayload(payload);
            msg.setMetadata(metadata);
            msg.setStatus(MaithilConstants.PENDING_DISPATCH);
            msg.setCorrelationId(orderId);
            eventPublisher.publish(msg);
        } catch (Exception ex) {
            log.warn("Failed publishing batch ORDER_CANCELLED for orderId={}: {}",
                    order.getId(), ex.getMessage());
        }
    }
}
