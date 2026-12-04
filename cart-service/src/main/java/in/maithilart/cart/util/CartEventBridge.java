package in.maithilart.cart.util;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import in.maithilart.cart.entity.Cart;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.context.provider.MicroserviceNameProvider;
import in.maithilart.common.dto.MaithilEventMessage;
import in.maithilart.common.event.publisher.MaithilEventPublisher;

@Component
public class CartEventBridge {

    private static final Logger log = LoggerFactory.getLogger(CartEventBridge.class);

    private final MaithilEventPublisher eventPublisher;
    private final MicroserviceNameProvider microserviceNameProvider;

    public CartEventBridge(
            @Autowired(required = false) MaithilEventPublisher eventPublisher,
            MicroserviceNameProvider microserviceNameProvider) {
        this.eventPublisher = eventPublisher;
        this.microserviceNameProvider = microserviceNameProvider;
    }

    public void publishCartAbandoned(Cart cart, int itemsCount) {
        if (eventPublisher == null || cart == null || cart.getCartId() == null || itemsCount <= 0) {
            return;
        }
        try {
            String cartId = cart.getCartId().toString();
            String userId = cart.getUserId() != null ? cart.getUserId().toString() : null;

            Map<String, Object> payload = new HashMap<>();
            payload.put("cartId", cartId);
            payload.put("userId", userId);
            payload.put("itemsCount", itemsCount);
            payload.put("status", cart.getStatus());

            Map<String, Object> metadata = new HashMap<>();
            metadata.put("IDEMPOTENCY-VALUE", "ABANDON-" + Instant.now().toEpochMilli());
            if (userId != null) {
                metadata.put("userId", userId);
                metadata.put("correlationId", userId);
            }

            MaithilEventMessage message = new MaithilEventMessage();
            message.setEventId(UUID.randomUUID().toString());
            message.setEventType(MaithilConstants.CART_ABANDONED_EVENT);
            message.setEntityType(MaithilConstants.ENTITY_CART);
            message.setEntityId(cartId);
            message.setOccurredAt(Instant.now());
            message.setPublisher(microserviceNameProvider.getMicroservicename());
            message.setPayload(payload);
            message.setMetadata(metadata);
            message.setStatus(MaithilConstants.PENDING_DISPATCH);
            message.setCorrelationId(userId != null ? userId : cartId);
            eventPublisher.publish(message);
        } catch (Exception ex) {
            log.warn("Failed publishing CART_ABANDONED for cartId={}: {}", cart.getCartId(), ex.getMessage());
        }
    }
}
