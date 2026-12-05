package in.maithilart.order.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.common.exception.MaithilException;
import in.maithilart.order.client.CartClient;
import in.maithilart.order.client.InventoryClient;
import in.maithilart.order.client.dto.CartItemResponse;
import in.maithilart.order.client.dto.CartResponse;
import in.maithilart.order.client.dto.InventoryStockResponse;
import in.maithilart.order.dto.OrderResponse;
import in.maithilart.order.dto.PlaceOrderRequest;
import in.maithilart.order.entity.Order;
import in.maithilart.order.entity.OrderAddress;
import in.maithilart.order.entity.OrderItem;
import in.maithilart.order.repository.OrderAddressHistoryRepository;
import in.maithilart.order.repository.OrderAddressRepository;
import in.maithilart.order.repository.OrderItemRepository;
import in.maithilart.order.repository.OrderRepository;
import in.maithilart.order.service.impl.OrderService;
import in.maithilart.order.util.OrderCurrentUserProvider;
import in.maithilart.order.util.OrderEventBridge;
import in.maithilart.order.util.OrderEventMetadataProvider;

class CheckoutOrderReuseTest {

    private OrderRepository orderRepository;
    private OrderItemRepository orderItemRepository;
    private OrderAddressRepository orderAddressRepository;
    private OrderAddressHistoryRepository orderAddressHistoryRepository;
    private CartClient cartClient;
    private InventoryClient inventoryClient;
    private OrderEventBridge orderEventBridge;
    private OrderService orderService;

    private UUID userId;
    private UUID productId;
    private UUID variantId;

    @BeforeEach
    void setUp() {
        orderRepository = mock(OrderRepository.class);
        orderItemRepository = mock(OrderItemRepository.class);
        orderAddressRepository = mock(OrderAddressRepository.class);
        orderAddressHistoryRepository = mock(OrderAddressHistoryRepository.class);
        cartClient = mock(CartClient.class);
        inventoryClient = mock(InventoryClient.class);
        orderEventBridge = mock(OrderEventBridge.class);

        orderService = new OrderService(
                orderRepository,
                orderItemRepository,
                orderAddressRepository,
                orderAddressHistoryRepository,
                cartClient,
                inventoryClient,
                orderEventBridge,
                mock(OrderEventMetadataProvider.class),
                mock(OrderCurrentUserProvider.class));

        userId = UUID.randomUUID();
        productId = UUID.randomUUID();
        variantId = UUID.randomUUID();
    }

    @Test
    void reusesOpenPendingOrderWithoutCreatingDuplicateOrRepublishingEvent() throws Exception {
        UUID existingOrderId = UUID.randomUUID();
        CartResponse cart = buildCart(variantId, 2, new BigDecimal("1200"));

        Order existingOrder = new Order();
        existingOrder.setId(existingOrderId);
        existingOrder.setUserId(userId);
        existingOrder.setStatus(MaithilConstants.ORDER_PAYMENT_PENDING);
        existingOrder.setPaymentStatus(MaithilConstants.PAYMENT_PENDING);
        existingOrder.setTotalAmount(new BigDecimal("1200"));
        existingOrder.setSubtotalAmount(new BigDecimal("1200"));
        existingOrder.setDiscountAmount(BigDecimal.ZERO);
        existingOrder.setHandlingFee(BigDecimal.ZERO);
        existingOrder.setPlatformFee(BigDecimal.ZERO);
        existingOrder.setDeliveryPartnerFee(BigDecimal.ZERO);
        existingOrder.setCurrency(MaithilConstants.INR);
        ReflectionTestUtils.setField(existingOrder, "createdAt", Instant.now().minusSeconds(60));

        OrderItem existingItem = new OrderItem();
        existingItem.setId(UUID.randomUUID());
        existingItem.setOrderId(existingOrderId);
        existingItem.setProductId(productId);
        existingItem.setVariantId(variantId);
        existingItem.setProductName("Madhubani Painting");
        existingItem.setQuantity(2);

        OrderAddress existingAddress = buildAddress(existingOrderId);

        when(cartClient.checkoutCart(userId.toString())).thenReturn(MaithilResponse.success("OK", "OK", cart));
        when(orderRepository.findByUserIdAndStatusInOrderByCreatedAtDesc(any(), any()))
                .thenReturn(List.of(existingOrder));
        when(orderItemRepository.findByOrderId(existingOrderId)).thenReturn(List.of(existingItem));
        when(orderAddressRepository.findByOrderId(existingOrderId)).thenReturn(Optional.of(existingAddress));
        when(orderRepository.findByIdAndUserId(existingOrderId, userId)).thenReturn(Optional.of(existingOrder));

        OrderResponse res = orderService.placeOrder(userId.toString(), buildPlaceRequest());

        assertEquals(existingOrderId, res.getOrderId());
        assertEquals(MaithilConstants.ORDER_PAYMENT_PENDING, res.getStatus());
        verify(orderEventBridge, never()).publishOrderCreated(any(), any(), any());
        verify(orderEventBridge, never()).publishOrderCancelled(any(), any());
    }

    @Test
    void cancelsStalePendingOrderAndCreatesNewOrderWhenCartChanges() throws Exception {
        UUID staleOrderId = UUID.randomUUID();
        CartResponse updatedCart = buildCart(variantId, 3, new BigDecimal("1800"));

        Order staleOrder = new Order();
        staleOrder.setId(staleOrderId);
        staleOrder.setUserId(userId);
        staleOrder.setStatus(MaithilConstants.ORDER_PAYMENT_PENDING);
        staleOrder.setPaymentStatus(MaithilConstants.PAYMENT_PENDING);
        staleOrder.setTotalAmount(new BigDecimal("1200"));
        staleOrder.setSubtotalAmount(new BigDecimal("1200"));
        staleOrder.setDiscountAmount(BigDecimal.ZERO);
        staleOrder.setHandlingFee(BigDecimal.ZERO);
        staleOrder.setPlatformFee(BigDecimal.ZERO);
        staleOrder.setDeliveryPartnerFee(BigDecimal.ZERO);
        staleOrder.setCurrency(MaithilConstants.INR);
        ReflectionTestUtils.setField(staleOrder, "createdAt", Instant.now().minusSeconds(60));

        OrderItem staleItem = new OrderItem();
        staleItem.setId(UUID.randomUUID());
        staleItem.setOrderId(staleOrderId);
        staleItem.setProductId(productId);
        staleItem.setVariantId(variantId);
        staleItem.setQuantity(2);

        InventoryStockResponse stock = new InventoryStockResponse();
        stock.setVariantId(variantId);
        stock.setAvailableQuantity(5);

        when(cartClient.checkoutCart(userId.toString())).thenReturn(MaithilResponse.success("OK", "OK", updatedCart));
        when(orderRepository.findByUserIdAndStatusInOrderByCreatedAtDesc(any(), any()))
                .thenReturn(List.of(staleOrder));
        when(orderItemRepository.findByOrderId(staleOrderId)).thenReturn(List.of(staleItem));
        when(inventoryClient.getBulkStocks(any())).thenReturn(MaithilResponse.success("OK", "OK", List.of(stock)));
        when(orderRepository.findByIdAndUserId(any(), any())).thenAnswer(inv -> {
            UUID id = inv.getArgument(0);
            Order fresh = new Order();
            fresh.setId(id);
            fresh.setUserId(userId);
            fresh.setStatus(MaithilConstants.ORDER_PAYMENT_PENDING);
            fresh.setPaymentStatus(MaithilConstants.PAYMENT_PENDING);
            fresh.setSubtotalAmount(new BigDecimal("1800"));
            fresh.setTotalAmount(new BigDecimal("1800"));
            return Optional.of(fresh);
        });
        when(orderAddressRepository.findByOrderId(any())).thenAnswer(inv -> Optional.of(buildAddress(inv.getArgument(0))));

        OrderResponse res = orderService.placeOrder(userId.toString(), buildPlaceRequest());

        assertNotEquals(staleOrderId, res.getOrderId());
        assertEquals(MaithilConstants.ORDER_PAYMENT_PENDING, res.getStatus());
        verify(orderEventBridge).publishOrderCancelled(staleOrder, "Replaced by updated cart checkout");
        verify(orderEventBridge).publishOrderCreated(any(), any(), any());
    }

    @Test
    void rejectsOrderSynchronouslyWhenStockInsufficient() {
        CartResponse cart = buildCart(variantId, 4, new BigDecimal("2400"));
        InventoryStockResponse stock = new InventoryStockResponse();
        stock.setVariantId(variantId);
        stock.setAvailableQuantity(1);

        when(cartClient.checkoutCart(userId.toString())).thenReturn(MaithilResponse.success("OK", "OK", cart));
        when(orderRepository.findByUserIdAndStatusInOrderByCreatedAtDesc(any(), any())).thenReturn(List.of());
        when(inventoryClient.getBulkStocks(any())).thenReturn(MaithilResponse.success("OK", "OK", List.of(stock)));

        assertThrows(MaithilException.class, () -> orderService.placeOrder(userId.toString(), buildPlaceRequest()));
        verify(orderRepository, never()).save(any());
        verify(orderEventBridge, never()).publishOrderCreated(any(), any(), any());
    }

    @Test
    void updateOrderStatusIsIdempotentAndSkipsDuplicateEventWhenUnchanged() throws Exception {
        UUID orderId = UUID.randomUUID();
        Order confirmed = new Order();
        confirmed.setId(orderId);
        confirmed.setUserId(userId);
        confirmed.setStatus(String.valueOf(MaithilConstants.ORDER_CONFIRMED));
        confirmed.setPaymentStatus(MaithilConstants.PAYMENT_SUCCESS);
        confirmed.setSubtotalAmount(new BigDecimal("500"));
        confirmed.setTotalAmount(new BigDecimal("500"));

        when(orderRepository.findLockedById(orderId)).thenReturn(Optional.of(confirmed));
        when(orderRepository.findByIdAndUserId(orderId, userId)).thenReturn(Optional.of(confirmed));
        when(orderAddressRepository.findByOrderId(orderId)).thenReturn(Optional.of(buildAddress(orderId)));
        when(orderItemRepository.findByOrderId(orderId)).thenReturn(List.of());

        OrderResponse res = orderService.updateOrderStatus(
                orderId,
                String.valueOf(MaithilConstants.ORDER_CONFIRMED),
                MaithilConstants.PAYMENT_SUCCESS);

        assertEquals(String.valueOf(MaithilConstants.ORDER_CONFIRMED), res.getStatus());
        verify(orderRepository, never()).save(any());
        verify(orderEventBridge, never()).publishOrderStatusUpdated(any(), any(), any());
    }

    private CartResponse buildCart(UUID vid, int qty, BigDecimal total) {
        CartItemResponse item = new CartItemResponse();
        item.setProductId(productId);
        item.setVariantId(vid);
        item.setProductName("Madhubani Painting");
        item.setQuantity(qty);
        item.setUnitPrice(new BigDecimal("600"));
        item.setDiscountedPrice(new BigDecimal("600"));

        CartResponse cart = new CartResponse();
        cart.setItems(List.of(item));
        cart.setItemTotalAmount(total);
        cart.setDiscountedItemTotalAmount(total);
        cart.setHandlingFee(BigDecimal.ZERO);
        cart.setPlatformFee(BigDecimal.ZERO);
        cart.setDeliveryPartnerFee(BigDecimal.ZERO);
        cart.setToPay(total);
        return cart;
    }

    private PlaceOrderRequest buildPlaceRequest() {
        PlaceOrderRequest req = new PlaceOrderRequest();
        req.setFullName("Rudra Jha");
        req.setPhoneNumber("9876543210");
        req.setAddressLine1("Darbhanga Road");
        req.setCity("Darbhanga");
        req.setState("Bihar");
        req.setCountry("India");
        req.setPostalCode("846004");
        return req;
    }

    private OrderAddress buildAddress(UUID orderId) {
        OrderAddress addr = new OrderAddress();
        addr.setId(UUID.randomUUID());
        addr.setOrderId(orderId);
        addr.setFullName("Rudra Jha");
        addr.setPhoneNumber("9876543210");
        addr.setAddressLine1("Darbhanga Road");
        addr.setCity("Darbhanga");
        addr.setState("Bihar");
        addr.setCountry("India");
        addr.setPostalCode("846004");
        return addr;
    }
}
