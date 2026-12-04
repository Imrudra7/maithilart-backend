package in.maithilart.payment.util;

import org.springframework.stereotype.Component;

import in.maithilart.common.annotation.PublishMaithilEvent;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.payment.dto.PaymentResponse;

/**
 * Separate Spring component so asynchronous webhook handlers can trigger
 * {@link PublishMaithilEvent} AOP advice cleanly without Spring self-invocation bypass.
 */
@Component
public class PaymentEventBridge {

    @PublishMaithilEvent(
        eventType = MaithilConstants.PAYMENT_SUCCESS,
        entityType = MaithilConstants.ENTITY_PAYMENT,
        entityIdField = "paymentId",
        correlationIdField = "orderId"
    )
    public PaymentResponse publishPaymentSuccess(PaymentResponse response) {
        return response;
    }

    @PublishMaithilEvent(
        eventType = MaithilConstants.PAYMENT_FAILED,
        entityType = MaithilConstants.ENTITY_PAYMENT,
        entityIdField = "paymentId",
        correlationIdField = "orderId"
    )
    public PaymentResponse publishPaymentFailed(PaymentResponse response) {
        return response;
    }

    @PublishMaithilEvent(
        eventType = MaithilConstants.PAYMENT_REFUNDED_EVENT,
        entityType = MaithilConstants.ENTITY_PAYMENT,
        entityIdField = "paymentId",
        correlationIdField = "orderId"
    )
    public PaymentResponse publishPaymentRefunded(PaymentResponse response) {
        return response;
    }
}
