package in.maithilart.payment.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.razorpay.RazorpayClient;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.context.provider.CurrentUserProvider;
import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.common.security.MaithilPrincipal;
import in.maithilart.payment.client.CartClient;
import in.maithilart.payment.client.OrderClient;
import in.maithilart.payment.client.dto.OrderResponse;
import in.maithilart.payment.dto.CreatePaymentRequest;
import in.maithilart.payment.dto.PaymentResponse;
import in.maithilart.payment.dto.VerifyPaymentRequest;
import in.maithilart.payment.entity.PaymentTransaction;
import in.maithilart.payment.repository.PaymentTransactionRepository;
import in.maithilart.payment.service.impl.PaymentService;
import in.maithilart.payment.service.impl.UpiGatewayService;
import in.maithilart.payment.util.PaymentEventBridge;
import in.maithilart.payment.util.PaymentEventMetadataProvider;
import in.maithilart.payment.util.RazorpayKeyProvider;

class PaymentGatewaySwitchAndCodTest {

    private PaymentTransactionRepository paymentTransactionRepository;
    private OrderClient orderClient;
    private CartClient cartClient;
    private UpiGatewayService upiGatewayService;
    private PaymentEventBridge paymentEventBridge;
    private PaymentService paymentService;

    private UUID userId;
    private UUID orderId;
    private MaithilPrincipal principal;

    @BeforeEach
    void setUp() {
        paymentTransactionRepository = mock(PaymentTransactionRepository.class);
        orderClient = mock(OrderClient.class);
        cartClient = mock(CartClient.class);
        upiGatewayService = mock(UpiGatewayService.class);
        paymentEventBridge = mock(PaymentEventBridge.class);
        RazorpayKeyProvider keyProvider = mock(RazorpayKeyProvider.class);
        when(keyProvider.getRazorpayKey()).thenReturn("rzp_test_key");

        CurrentUserProvider currentUserProvider = mock(CurrentUserProvider.class);
        userId = UUID.randomUUID();
        orderId = UUID.randomUUID();
        principal = mock(MaithilPrincipal.class);
        when(principal.getUserId()).thenReturn(userId.toString());
        when(currentUserProvider.getCurrentUser()).thenReturn(principal);

        paymentService = new PaymentService(
                paymentTransactionRepository,
                orderClient,
                cartClient,
                mock(RazorpayClient.class),
                keyProvider,
                mock(PaymentEventMetadataProvider.class),
                currentUserProvider,
                new ObjectMapper(),
                upiGatewayService,
                paymentEventBridge);
    }

    @Test
    void switchingPendingRazorpayTransactionToUpiReturnsFreshPaymentUrl() {
        OrderResponse order = new OrderResponse();
        order.setOrderId(orderId);
        order.setStatus(MaithilConstants.ORDER_PAYMENT_PENDING);
        order.setToPay(new BigDecimal("999.00"));

        PaymentTransaction existingRzp = new PaymentTransaction();
        existingRzp.setPaymentId(UUID.randomUUID());
        existingRzp.setOrderId(orderId);
        existingRzp.setUserId(userId);
        existingRzp.setPaymentProvider(MaithilConstants.RAZORPAY);
        existingRzp.setStatus(MaithilConstants.PAYMENT_PENDING);
        existingRzp.setProviderOrderId("order_rzp_123");

        when(orderClient.getOrder(orderId)).thenReturn(MaithilResponse.success("OK", "OK", order));
        when(paymentTransactionRepository.findByOrderId(orderId)).thenReturn(Optional.of(existingRzp));
        when(paymentTransactionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(upiGatewayService.createOrder(eq(orderId.toString()), eq(999.0), eq(principal))).thenReturn(Map.of(
                "success", true,
                "data", Map.of(
                        "order_id", "upi_ord_789",
                        "client_order_id", orderId.toString(),
                        "amount", "999.00",
                        "currency", "INR",
                        "status", "created",
                        "payment_url", "https://upi.maithilart.in/pay/upi_ord_789",
                        "upi_intent", "upi://pay?pa=test@upi",
                        "expires_at", OffsetDateTime.now().plusMinutes(15).toString())));

        CreatePaymentRequest req = new CreatePaymentRequest();
        req.setOrderId(orderId);

        PaymentResponse response = paymentService.createPaymentUPIGateWay(principal, req);

        assertEquals("UPI_GATEWAY", response.getGateway());
        assertEquals("upi_ord_789", response.getGatewayOrderId());
        assertNotNull(response.getUpiPaymentResponse());
        assertEquals("https://upi.maithilart.in/pay/upi_ord_789", response.getUpiPaymentResponse().getPaymentUrl());
    }

    @Test
    void confirmsCodOrderSynchronouslyWithoutOpeningRazorpay() {
        OrderResponse order = new OrderResponse();
        order.setOrderId(orderId);
        order.setStatus(MaithilConstants.ORDER_PAYMENT_PENDING);
        order.setToPay(new BigDecimal("750.00"));

        when(orderClient.getOrder(orderId)).thenReturn(MaithilResponse.success("OK", "OK", order));
        when(paymentTransactionRepository.findByOrderId(orderId)).thenReturn(Optional.empty());
        when(paymentTransactionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        CreatePaymentRequest req = new CreatePaymentRequest();
        req.setOrderId(orderId);

        PaymentResponse response = paymentService.createCodPayment(userId.toString(), req);

        assertEquals("COD", response.getGateway());
        assertEquals("COD_CONFIRMED", response.getStatus());
        verify(orderClient).updateOrderStatus(orderId, String.valueOf(MaithilConstants.ORDER_CONFIRMED), "COD_PENDING");
        verify(cartClient).clearCart(userId.toString());
    }

    @Test
    void verifyPaymentIsIdempotentWhenWebhookAlreadyConfirmed() {
        UUID paymentId = UUID.randomUUID();
        PaymentTransaction alreadyPaid = new PaymentTransaction();
        alreadyPaid.setPaymentId(paymentId);
        alreadyPaid.setOrderId(orderId);
        alreadyPaid.setUserId(userId);
        alreadyPaid.setPaymentProvider(MaithilConstants.RAZORPAY);
        alreadyPaid.setStatus(MaithilConstants.PAYMENT_SUCCESS);
        alreadyPaid.setProviderOrderId("order_rzp_done");
        alreadyPaid.setProviderPaymentId("pay_rzp_done");

        when(paymentTransactionRepository.findLockedByPaymentId(paymentId)).thenReturn(Optional.of(alreadyPaid));

        VerifyPaymentRequest req = new VerifyPaymentRequest();
        req.setPaymentId(paymentId);
        req.setProviderOrderId("order_rzp_done");
        req.setProviderPaymentId("pay_rzp_done");
        req.setProviderSignature("sig");

        PaymentResponse res = paymentService.verifyPayment(req);

        assertEquals(MaithilConstants.PAYMENT_SUCCESS, res.getStatus());
        verify(paymentEventBridge, never()).publishPaymentSuccess(any());
        verify(orderClient, never()).updateOrderStatus(any(), any(), any());
    }
}
