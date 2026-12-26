package in.maithilart.cart.watcher;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import in.maithilart.cart.service.ICartService;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.context.provider.CommunicatorSecretProvider;
import in.maithilart.common.context.provider.MicroserviceNameProvider;
import in.maithilart.common.dto.DeliveryRecord;
import in.maithilart.common.event.poller.MaithilEventPoller;
import in.maithilart.common.event.util.Messenger;

class CartWatcherAsyncClearTest {

    private MaithilEventPoller eventPoller;
    private ICartService cartService;
    private CartWatcher cartWatcher;

    @BeforeEach
    void setUp() {
        eventPoller = mock(MaithilEventPoller.class);
        cartService = mock(ICartService.class);
        Messenger messenger = new Messenger(() -> "test-secret");
        MicroserviceNameProvider serviceNameProvider = () -> "cart-service";
        cartWatcher = new CartWatcher(eventPoller, messenger, serviceNameProvider, cartService, Runnable::run);
    }

    @Test
    void paymentSuccessClearsCartWithCutoffAndMarksDeliverySuccess() {
        UUID deliveryId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Instant cutoff = Instant.parse("2026-12-26T10:15:00Z");

        DeliveryRecord record = new DeliveryRecord();
        record.setDeliveryId(deliveryId);
        record.setEntityId(UUID.randomUUID().toString());
        record.setEventType(MaithilConstants.PAYMENT_SUCCESS);
        record.setCreatedAt(cutoff);
        record.setPayload("{\"userId\":\"" + userId + "\",\"updatedAt\":\"2026-12-26T10:15:00Z\"}");

        when(eventPoller.pollPendingDeliveries("cart-service", 50)).thenReturn(List.of(record));

        cartWatcher.poll();

        verify(cartService).clearCartBefore(userId.toString(), cutoff);
        verify(eventPoller).markSuccess(deliveryId);
    }

    @Test
    void orderConfirmedCodClearsCartWhileOrderShippedDoesNot() {
        UUID confirmedDeliveryId = UUID.randomUUID();
        UUID shippedDeliveryId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Instant cutoff = Instant.parse("2026-12-26T10:20:00Z");

        DeliveryRecord confirmed = new DeliveryRecord();
        confirmed.setDeliveryId(confirmedDeliveryId);
        confirmed.setEntityId(UUID.randomUUID().toString());
        confirmed.setEventType(MaithilConstants.ORDER_STATUS_UPDATED_EVENT);
        confirmed.setCreatedAt(cutoff);
        confirmed.setPayload("{\"userId\":\"" + userId + "\",\"status\":\"ORDER_CONFIRMED\",\"paymentStatus\":\"COD_PENDING\",\"updatedAt\":\"2026-12-26T10:20:00Z\"}");

        DeliveryRecord shipped = new DeliveryRecord();
        shipped.setDeliveryId(shippedDeliveryId);
        shipped.setEntityId(UUID.randomUUID().toString());
        shipped.setEventType(MaithilConstants.ORDER_STATUS_UPDATED_EVENT);
        shipped.setCreatedAt(cutoff.plusSeconds(60));
        shipped.setPayload("{\"userId\":\"" + userId + "\",\"status\":\"ORDER_SHIPPED\"}");

        when(eventPoller.pollPendingDeliveries("cart-service", 50)).thenReturn(List.of(confirmed, shipped));

        cartWatcher.poll();

        verify(cartService).clearCartBefore(eq(userId.toString()), eq(cutoff));
        verify(cartService, never()).clearCartBefore(eq(userId.toString()), eq(cutoff.plusSeconds(60)));
        verify(eventPoller).markSuccess(confirmedDeliveryId);
        verify(eventPoller).markSuccess(shippedDeliveryId);
    }
}
