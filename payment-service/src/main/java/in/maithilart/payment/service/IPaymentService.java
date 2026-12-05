package in.maithilart.payment.service;

import java.util.UUID;

import in.maithilart.common.security.MaithilPrincipal;
import in.maithilart.payment.dto.CreatePaymentRequest;
import in.maithilart.payment.dto.PaymentResponse;
import in.maithilart.payment.dto.VerifyPaymentRequest;
import jakarta.validation.Valid;

public interface  IPaymentService {

	PaymentResponse createPayment(String name, CreatePaymentRequest request);

	PaymentResponse getPayment(UUID paymentId, String name);

	PaymentResponse getPaymentByOrder(UUID orderId, String name);

	void handleWebhook(String payload, String signature);

	PaymentResponse verifyPayment(@Valid VerifyPaymentRequest request);

	void handleGatewayWebhook(String payload, String gatewaySignature, String eventId, String eventType);

	PaymentResponse createPaymentUPIGateWay(MaithilPrincipal principal, CreatePaymentRequest request);

	PaymentResponse createCodPayment(String userId, CreatePaymentRequest request);

}
