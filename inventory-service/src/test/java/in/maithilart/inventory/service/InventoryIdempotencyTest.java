package in.maithilart.inventory.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.inventory.client.OrderClient;
import in.maithilart.inventory.client.dto.OrderItemResponse;
import in.maithilart.inventory.client.dto.OrderResponse;
import in.maithilart.inventory.entity.VariantStock;
import in.maithilart.inventory.repository.StockMovementRepository;
import in.maithilart.inventory.repository.VariantStockRepository;
import in.maithilart.inventory.service.impl.InventoryService;
import in.maithilart.inventory.util.InventoryEventBridge;

class InventoryIdempotencyTest {

    private VariantStockRepository stockRepository;
    private StockMovementRepository movementRepository;
    private OrderClient orderClient;
    private InventoryService inventoryService;

    private UUID orderId;
    private UUID variantId;

    @BeforeEach
    void setUp() {
        stockRepository = mock(VariantStockRepository.class);
        movementRepository = mock(StockMovementRepository.class);
        orderClient = mock(OrderClient.class);

        inventoryService = new InventoryService(
                stockRepository,
                movementRepository,
                orderClient,
                mock(InventoryEventBridge.class),
                "inventory-service",
                5);

        orderId = UUID.randomUUID();
        variantId = UUID.randomUUID();
    }

    @Test
    void skipsDuplicateReservationWhenOrderAlreadyReserved() {
        OrderItemResponse item = new OrderItemResponse();
        item.setVariantId(variantId);
        item.setQuantity(2);

        when(movementRepository.existsByOrderIdAndMovementType(orderId, "ORDER_RESERVED")).thenReturn(true);

        inventoryService.handleOrderCreated(orderId, List.of(item));

        verify(stockRepository, never()).reserveStockAtomic(any(), anyInt());
    }

    @Test
    void confirmsReservedStockWhenOrderStatusMovesToOrderConfirmed() {
        OrderItemResponse item = new OrderItemResponse();
        item.setVariantId(variantId);
        item.setQuantity(1);

        OrderResponse orderResponse = new OrderResponse();
        orderResponse.setItems(List.of(item));

        VariantStock stock = new VariantStock();
        stock.setVariantId(variantId);
        stock.setProductId(UUID.randomUUID());
        stock.setAvailableQuantity(4);
        stock.setReservedQuantity(0);

        when(movementRepository.existsByOrderIdAndMovementType(orderId, "PAYMENT_CONFIRMED_DEDUCTION"))
                .thenReturn(false);
        when(movementRepository.existsByOrderIdAndMovementType(orderId, "ORDER_RESERVED"))
                .thenReturn(true);
        when(orderClient.getInternalOrder(orderId))
                .thenReturn(MaithilResponse.success("OK", "OK", orderResponse));
        when(stockRepository.confirmReservationAtomic(variantId, 1)).thenReturn(1);
        when(stockRepository.findByVariantId(variantId)).thenReturn(Optional.of(stock));

        inventoryService.handleOrderStatusUpdated(orderId, String.valueOf(MaithilConstants.ORDER_CONFIRMED), null);

        verify(stockRepository).confirmReservationAtomic(eq(variantId), eq(1));
    }
}
