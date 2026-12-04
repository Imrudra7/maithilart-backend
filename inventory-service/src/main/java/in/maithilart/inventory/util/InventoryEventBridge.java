package in.maithilart.inventory.util;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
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
import in.maithilart.inventory.entity.VariantStock;

@Component
public class InventoryEventBridge {

    private static final Logger log = LoggerFactory.getLogger(InventoryEventBridge.class);

    private final MaithilEventPublisher eventPublisher;
    private final MicroserviceNameProvider microserviceNameProvider;

    public InventoryEventBridge(
            @Autowired(required = false) MaithilEventPublisher eventPublisher,
            MicroserviceNameProvider microserviceNameProvider) {
        this.eventPublisher = eventPublisher;
        this.microserviceNameProvider = microserviceNameProvider;
    }

    public void publishLowStockAlert(VariantStock stock, int threshold) {
        if (eventPublisher == null || stock == null || stock.getVariantId() == null) {
            return;
        }
        try {
            int available = stock.getAvailableQuantity() != null ? stock.getAvailableQuantity() : 0;
            if (available > threshold) {
                return;
            }
            Map<String, Object> payload = new HashMap<>();
            payload.put("variantId", stock.getVariantId().toString());
            payload.put("productId", stock.getProductId() != null ? stock.getProductId().toString() : "");
            payload.put("availableQuantity", available);
            payload.put("reservedQuantity", stock.getReservedQuantity() != null ? stock.getReservedQuantity() : 0);
            payload.put("threshold", threshold);
            payload.put("outOfStock", available <= 0);
            payload.put("warehouseCode", stock.getWarehouseCode() != null ? stock.getWarehouseCode() : "DEFAULT");

            publish(
                    MaithilConstants.INVENTORY_LOW_STOCK_EVENT,
                    stock.getVariantId().toString(),
                    stock.getProductId() != null ? stock.getProductId().toString() : stock.getVariantId().toString(),
                    payload,
                    "low-" + available + "-" + Instant.now().getEpochSecond());
        } catch (Exception ex) {
            log.warn("Failed to publish INVENTORY_LOW_STOCK alert for variantId={}: {}",
                    stock.getVariantId(), ex.getMessage());
        }
    }

    public void publishBatchLowStockSummary(int threshold, int lowStockCount, long outOfStockCount,
            List<Map<String, Object>> variants) {
        if (eventPublisher == null || lowStockCount <= 0) {
            return;
        }
        try {
            String batchEntityId = UUID.randomUUID().toString();
            Map<String, Object> payload = new HashMap<>();
            payload.put("threshold", threshold);
            payload.put("lowStockCount", lowStockCount);
            payload.put("outOfStockCount", outOfStockCount);
            payload.put("variants", variants);
            payload.put("outOfStock", outOfStockCount > 0);
            payload.put("warehouseCode", "ALL");

            publish(
                    MaithilConstants.INVENTORY_LOW_STOCK_EVENT,
                    batchEntityId,
                    batchEntityId,
                    payload,
                    "batch-" + Instant.now().toEpochMilli());
        } catch (Exception ex) {
            log.warn("Failed to publish batch INVENTORY_LOW_STOCK alert: {}", ex.getMessage());
        }
    }

    private void publish(String eventType, String entityId, String correlationId,
            Map<String, Object> payload, String idempotencySuffix) throws Exception {
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("IDEMPOTENCY-VALUE", idempotencySuffix);
        if (correlationId != null) {
            metadata.put("correlationId", correlationId);
        }

        MaithilEventMessage message = new MaithilEventMessage();
        message.setEventId(UUID.randomUUID().toString());
        message.setEventType(eventType);
        message.setEntityType(MaithilConstants.ENTITY_INVENTORY);
        message.setEntityId(entityId);
        message.setOccurredAt(Instant.now());
        message.setPublisher(microserviceNameProvider.getMicroservicename());
        message.setPayload(payload);
        message.setMetadata(metadata);
        message.setStatus(MaithilConstants.PENDING_DISPATCH);
        message.setCorrelationId(correlationId);
        eventPublisher.publish(message);
    }
}
