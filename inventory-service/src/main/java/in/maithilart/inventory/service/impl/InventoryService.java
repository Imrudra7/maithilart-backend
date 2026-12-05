package in.maithilart.inventory.service.impl;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.common.exception.MaithilException;
import in.maithilart.inventory.client.OrderClient;
import in.maithilart.inventory.client.dto.OrderItemResponse;
import in.maithilart.inventory.client.dto.OrderResponse;
import in.maithilart.inventory.client.dto.ProductVariantResponse;
import in.maithilart.inventory.dto.InventoryResponse;
import in.maithilart.inventory.entity.StockMovement;
import in.maithilart.inventory.entity.VariantStock;
import in.maithilart.inventory.repository.StockMovementRepository;
import in.maithilart.inventory.repository.VariantStockRepository;
import in.maithilart.inventory.service.IInventoryService;
import in.maithilart.inventory.util.InventoryEventBridge;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class InventoryService implements IInventoryService {

    private static final Set<String> STOCK_RELEASE_STATUSES = Set.of(
            MaithilConstants.ORDER_CANCELLED,
            "CANCELLED",
            MaithilConstants.ORDER_PAYMENT_FAILED,
            "PAYMENT_FAILED",
            "FAILED");

    private final VariantStockRepository stockRepository;
    private final StockMovementRepository movementRepository;
    private final OrderClient orderClient;
    private final InventoryEventBridge inventoryEventBridge;
    private final String systemActor;
    private final int lowStockThreshold;

    public InventoryService(VariantStockRepository stockRepository, StockMovementRepository movementRepository,
            OrderClient orderClient, InventoryEventBridge inventoryEventBridge,
            @Value("${inventory.stock.movement.system-actor:inventory-service}") String systemActor,
            @Value("${inventory.low-stock.threshold:5}") int lowStockThreshold) {
        this.stockRepository = stockRepository;
        this.movementRepository = movementRepository;
        this.orderClient = orderClient;
        this.inventoryEventBridge = inventoryEventBridge;
        this.systemActor = systemActor;
        this.lowStockThreshold = lowStockThreshold;
    }

    @Override
    @Transactional
    public void initializeStock(UUID productId, UUID variantId, int initialQty) {
        stockRepository.findByVariantId(variantId).ifPresent(s -> {
            throw new IllegalStateException("Stock already initialized for variant: " + variantId);
        });

        VariantStock stock = new VariantStock();
        stock.setId(UUID.randomUUID());
        stock.setProductId(productId);
        stock.setVariantId(variantId);
        stock.setAvailableQuantity(initialQty);
        stock.setReservedQuantity(0);

        VariantStock saved = stockRepository.save(stock);
        recordMovement(saved, null, "INITIAL_STOCK", initialQty, 0, safe(saved.getAvailableQuantity()), 0,
                safe(saved.getReservedQuantity()), "Stock initialized for product variant", systemActor);
    }

    @Override
    @Transactional
    public void reserveStock(UUID variantId, int qty) {
        reserveStock(variantId, qty, null);
    }

    private void reserveStock(UUID variantId, int qty, UUID orderId) {
        int rowsUpdated = stockRepository.reserveStockAtomic(variantId, qty);

        if (rowsUpdated == 0) {
            throw new MaithilException(MaithilConstants.FAILED_STATUS,
                    "Insufficient stock or variant not found for ID: " + variantId);
        }

        VariantStock after = getStockAfterMutation(variantId);
        recordMovement(after, orderId, "ORDER_RESERVED", -qty, safe(after.getAvailableQuantity()) + qty,
                safe(after.getAvailableQuantity()), safe(after.getReservedQuantity()) - qty,
                safe(after.getReservedQuantity()), "Stock reserved for order/cart flow", systemActor);
        inventoryEventBridge.publishLowStockAlert(after, lowStockThreshold);
    }

    @Override
    @Transactional
    public void confirmStock(UUID variantId, int qty) {
        confirmStock(variantId, qty, null);
    }

    private void confirmStock(UUID variantId, int qty, UUID orderId) {
        int rowsUpdated = stockRepository.confirmReservationAtomic(variantId, qty);

        if (rowsUpdated == 0) {
            throw new RuntimeException("Failed to confirm stock reservation. Invalid quantity or ID: " + variantId);
        }

        VariantStock after = getStockAfterMutation(variantId);
        recordMovement(after, orderId, "PAYMENT_CONFIRMED_DEDUCTION", -qty, safe(after.getAvailableQuantity()),
                safe(after.getAvailableQuantity()), safe(after.getReservedQuantity()) + qty,
                safe(after.getReservedQuantity()), "Reserved stock confirmed after payment success", systemActor);
    }

    @Override
    @Transactional
    public void releaseStock(UUID variantId, int qty) {
        releaseStock(variantId, qty, null);
    }

    private void releaseStock(UUID variantId, int qty, UUID orderId) {
        int rowsUpdated = stockRepository.releaseReservationAtomic(variantId, qty);

        if (rowsUpdated == 0) {
            throw new RuntimeException("Failed to release stock reservation. Invalid quantity or ID: " + variantId);
        }

        VariantStock after = getStockAfterMutation(variantId);
        recordMovement(after, orderId, "ORDER_RELEASED", qty, safe(after.getAvailableQuantity()) - qty,
                safe(after.getAvailableQuantity()), safe(after.getReservedQuantity()) + qty,
                safe(after.getReservedQuantity()), "Reserved stock released back to available stock", systemActor);
    }

    @Override
    @Transactional(readOnly = true)
    public int getAvailableStock(UUID variantId) {
        return stockRepository.findByVariantId(variantId).map(VariantStock::getAvailableQuantity).orElse(0);
    }

    @Override
    @Transactional
    public void handlePaymentSuccess(UUID orderId) {
        if (orderId != null
                && movementRepository.existsByOrderIdAndMovementType(orderId, "PAYMENT_CONFIRMED_DEDUCTION")) {
            return;
        }

        MaithilResponse<OrderResponse> orderResponse = orderClient.getInternalOrder(orderId);

        if (orderResponse != null && orderResponse.isSuccess() && orderResponse.getData() != null) {
            confirmOrderItems(orderId, orderResponse.getData().getItems());
        } else {
            throw new MaithilException(MaithilConstants.FAILED_STATUS,
                    "Failed to fetch order details from Order Service for ID: " + orderId);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public InventoryResponse getStockDetails(UUID variantId) {
        return stockRepository.findByVariantId(variantId)
                .map(stock -> new InventoryResponse(stock.getVariantId(), stock.getProductId(),
                        stock.getAvailableQuantity(), stock.getReservedQuantity(), stock.getWarehouseCode(),
                        stock.getUpdatedAt()))
                .orElseThrow(() -> new RuntimeException("Stock record not found for variant: " + variantId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<InventoryResponse> getAvailableStocks() {
        return stockRepository.findAll().stream()
                .map(stock -> new InventoryResponse(stock.getVariantId(), stock.getProductId(),
                        stock.getAvailableQuantity(), stock.getReservedQuantity(), stock.getWarehouseCode(),
                        stock.getUpdatedAt()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<InventoryResponse> getAvailableStocksByVariantIds(List<UUID> variantIds) {
        if (variantIds == null || variantIds.isEmpty()) {
            return Collections.emptyList();
        }

        return stockRepository.findByVariantIdIn(variantIds).stream()
                .map(stock -> new InventoryResponse(stock.getVariantId(), stock.getProductId(),
                        stock.getAvailableQuantity(), stock.getReservedQuantity(), stock.getWarehouseCode(),
                        stock.getUpdatedAt()))
                .toList();
    }

    @Transactional
    @Override
    public void handleProductCreated(String productId, List<ProductVariantResponse> variants) {
        for (ProductVariantResponse variant : variants) {
            stockRepository.findByVariantId(variant.getId()).ifPresent(s -> {
                throw new MaithilException(MaithilConstants.FAILED_STATUS,
                        "Stock already initialized for variant: " + variant.getId());
            });
            initializeStock(UUID.fromString(productId), variant.getId(), variant.getStockQuantity());
        }
    }

    @Transactional
    @Override
    public void handleProductUpdated(String productId, List<ProductVariantResponse> variants) {
        if (null == productId || null == variants || variants.isEmpty()) {
            throw new MaithilException(MaithilConstants.FAILED_STATUS,
                    "Stock updation after product update got failed, either productId or variants are empty.");
        }

        for (ProductVariantResponse variant : variants) {
            Optional<VariantStock> opStock = stockRepository.findByProductIdAndVariantId(UUID.fromString(productId),
                    variant.getId());

            if (opStock.isEmpty()) {
                initializeStock(UUID.fromString(productId), variant.getId(), safeStockQuantity(variant));
                continue;
            }

            VariantStock stock = opStock.get();
            int availableBefore = safe(stock.getAvailableQuantity());
            int reservedBefore = safe(stock.getReservedQuantity());
            stock.setAvailableQuantity(safeStockQuantity(variant));

            VariantStock saved = stockRepository.save(stock);
            int availableAfter = safe(saved.getAvailableQuantity());
            if (availableBefore != availableAfter) {
                recordMovement(saved, null, "PRODUCT_UPDATED_STOCK_SYNC", availableAfter - availableBefore,
                        availableBefore, availableAfter, reservedBefore, safe(saved.getReservedQuantity()),
                        "Stock synced after product variant update", systemActor);
                if (availableAfter <= lowStockThreshold) {
                    inventoryEventBridge.publishLowStockAlert(saved, lowStockThreshold);
                }
            }
        }
    }

    private VariantStock getStockAfterMutation(UUID variantId) {
        return stockRepository.findByVariantId(variantId)
                .orElseThrow(() -> new MaithilException(MaithilConstants.FAILED_STATUS,
                        "Stock mutation succeeded but stock record could not be found for variant: " + variantId));
    }

    private void recordMovement(VariantStock stock, UUID orderId, String movementType, int quantityDelta,
            int availableBefore, int availableAfter, int reservedBefore, int reservedAfter, String reason,
            String adjustedBy) {
        StockMovement movement = new StockMovement();
        movement.setMovementId(UUID.randomUUID());
        movement.setProductId(stock.getProductId());
        movement.setVariantId(stock.getVariantId());
        movement.setOrderId(orderId);
        movement.setMovementType(movementType);
        movement.setQuantityDelta(quantityDelta);
        movement.setAvailableBefore(availableBefore);
        movement.setAvailableAfter(availableAfter);
        movement.setReservedBefore(reservedBefore);
        movement.setReservedAfter(reservedAfter);
        movement.setReason(reason);
        movement.setAdjustedBy(adjustedBy);
        movementRepository.save(movement);
    }

    private int safe(Integer value) {
        return value == null ? 0 : value;
    }

    private int safeStockQuantity(ProductVariantResponse variant) {
        return variant.getStockQuantity() == null ? 0 : variant.getStockQuantity();
    }

    @Transactional
    @Override
    public void handleOrderStatusUpdated(List<OrderItemResponse> items) {
        handleOrderStatusUpdated(null, null, items);
    }

    @Transactional
    @Override
    public void handleOrderStatusUpdated(UUID orderId, List<OrderItemResponse> items) {
        handleOrderStatusUpdated(orderId, null, items);
    }

    @Transactional
    @Override
    public void handleOrderStatusUpdated(UUID orderId, String orderStatus, List<OrderItemResponse> items) {
        if (orderStatus == null) {
            return;
        }
        String normalized = orderStatus.trim().toUpperCase(Locale.ROOT);
        if (STOCK_RELEASE_STATUSES.contains(normalized)) {
            if (orderId != null && movementRepository.existsByOrderIdAndMovementType(orderId, "ORDER_RELEASED")) {
                return;
            }
            List<OrderItemResponse> effectiveItems = resolveOrderItems(orderId, items);
            releaseOrderItemsSafely(orderId, effectiveItems);
            return;
        }
        if ((String.valueOf(MaithilConstants.ORDER_CONFIRMED).equals(normalized) || "CONFIRMED".equals(normalized))
                && orderId != null
                && !movementRepository.existsByOrderIdAndMovementType(orderId, "PAYMENT_CONFIRMED_DEDUCTION")) {
            List<OrderItemResponse> effectiveItems = resolveOrderItems(orderId, items);
            confirmOrderItems(orderId, effectiveItems);
        }
    }

    @Transactional
    @Override
    public void handleOrderCancelled(UUID orderId, List<OrderItemResponse> items) {
        if (orderId != null && movementRepository.existsByOrderIdAndMovementType(orderId, "ORDER_RELEASED")) {
            return;
        }
        List<OrderItemResponse> effectiveItems = resolveOrderItems(orderId, items);
        releaseOrderItemsSafely(orderId, effectiveItems);
    }

    private List<OrderItemResponse> resolveOrderItems(UUID orderId, List<OrderItemResponse> items) {
        if ((items == null || items.isEmpty()) && orderId != null) {
            MaithilResponse<OrderResponse> orderResponse = orderClient.getInternalOrder(orderId);
            if (orderResponse != null && orderResponse.getData() != null) {
                return orderResponse.getData().getItems();
            }
        }
        return items;
    }

    private void confirmOrderItems(UUID orderId, List<OrderItemResponse> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        boolean alreadyReserved = orderId != null
                && movementRepository.existsByOrderIdAndMovementType(orderId, "ORDER_RESERVED");
        for (OrderItemResponse item : items) {
            int qty = item.getQuantity() != null ? item.getQuantity() : 0;
            if (qty <= 0 || item.getVariantId() == null) {
                continue;
            }
            // Handle fast payment completion racing ahead of async ORDER_CREATED polling
            if (!alreadyReserved) {
                reserveStock(item.getVariantId(), qty, orderId);
            }
            confirmStock(item.getVariantId(), qty, orderId);
        }
    }

    @Transactional
    @Override
    public void handleProductDeleted(UUID productId) {
        if (productId == null) {
            return;
        }
        List<VariantStock> stocks = stockRepository.findByProductId(productId);
        for (VariantStock stock : stocks) {
            int availableBefore = safe(stock.getAvailableQuantity());
            if (availableBefore > 0) {
                stock.setAvailableQuantity(0);
                VariantStock saved = stockRepository.save(stock);
                recordMovement(saved, null, "PRODUCT_DELETED_STOCK_ZEROED", -availableBefore, availableBefore,
                        0, safe(saved.getReservedQuantity()), safe(saved.getReservedQuantity()),
                        "Available stock zeroed after product deletion", systemActor);
            }
        }
    }

    private void releaseOrderItemsSafely(UUID orderId, List<OrderItemResponse> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        for (OrderItemResponse item : items) {
            int qty = item.getQuantity() != null ? item.getQuantity() : 0;
            if (qty <= 0 || item.getVariantId() == null) {
                continue;
            }
            VariantStock current = stockRepository.findByVariantId(item.getVariantId()).orElse(null);
            if (current == null || safe(current.getReservedQuantity()) <= 0) {
                continue;
            }
            int releaseQty = Math.min(qty, safe(current.getReservedQuantity()));
            releaseStock(item.getVariantId(), releaseQty, orderId);
        }
    }

    @Transactional
    @Override
    public void handleOrderCreated(List<OrderItemResponse> items) {
        handleOrderCreated(null, items);
    }

    @Transactional
    @Override
    public void handleOrderCreated(UUID orderId, List<OrderItemResponse> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        if (orderId != null && (movementRepository.existsByOrderIdAndMovementType(orderId, "ORDER_RESERVED")
                || movementRepository.existsByOrderIdAndMovementType(orderId, "PAYMENT_CONFIRMED_DEDUCTION")
                || movementRepository.existsByOrderIdAndMovementType(orderId, "ORDER_RELEASED"))) {
            return;
        }
        for (OrderItemResponse item : items) {
            int qty = item.getQuantity() != null ? item.getQuantity() : 0;
            if (qty <= 0 || item.getVariantId() == null) {
                continue;
            }
            reserveStock(item.getVariantId(), qty, orderId);
        }
    }
}
