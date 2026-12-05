package in.maithilart.payment.controller;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import in.maithilart.common.annotation.Idempotent;
import in.maithilart.common.annotation.PublishMaithilEvent;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.common.security.MaithilPrincipal;
import in.maithilart.payment.dto.CreatePaymentRequest;
import in.maithilart.payment.dto.PaymentResponse;
import in.maithilart.payment.dto.VerifyPaymentRequest;
import in.maithilart.payment.service.IPaymentService;
import in.maithilart.payment.util.PaymentCurrentUserProvider;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/payment/api")
public class PaymentController {

	private final IPaymentService paymentService;
	private final PaymentCurrentUserProvider currentUserProvider;

	public PaymentController(IPaymentService paymentService, PaymentCurrentUserProvider currentUserProvider) {
		this.paymentService = paymentService;
		this.currentUserProvider = currentUserProvider;
	}

	/**
	 * User creates payment for an order.
	 */
	@Idempotent(ttlMinutes = 30)
	@PostMapping
	public ResponseEntity<MaithilResponse<PaymentResponse>> createPayment(@RequestBody CreatePaymentRequest request) {
		MaithilPrincipal principal = currentUserProvider.getCurrentUser();
		PaymentResponse response = paymentService.createPayment(principal.getUserId(), request);

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.PAYMENT_CREATED,
				MaithilConstants.PAYMENT_CREATED_MESSAGE, response));
	}

	/**
	 * User creates payment for an order.
	 */
	@Idempotent(ttlMinutes = 30)
	@PostMapping("/upi")
	public ResponseEntity<MaithilResponse<PaymentResponse>> createPaymentUPIGateway(@RequestBody CreatePaymentRequest request) {
		MaithilPrincipal principal = currentUserProvider.getCurrentUser();
		PaymentResponse response = paymentService.createPaymentUPIGateWay(principal, request);

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.PAYMENT_CREATED,
				MaithilConstants.PAYMENT_CREATED_MESSAGE, response));
	}

	/**
	 * User confirms Cash on Delivery for an existing pending order.
	 */
	@Idempotent(ttlMinutes = 30)
	@PostMapping("/cod")
	public ResponseEntity<MaithilResponse<PaymentResponse>> createCodPayment(@RequestBody CreatePaymentRequest request) {
		MaithilPrincipal principal = currentUserProvider.getCurrentUser();
		PaymentResponse response = paymentService.createCodPayment(principal.getUserId(), request);

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.PAYMENT_CREATED,
				MaithilConstants.PAYMENT_CREATED_MESSAGE, response));
	}

	/**
	 * Get payment by paymentId.
	 */
	@GetMapping("/{paymentId}")
	public ResponseEntity<MaithilResponse<PaymentResponse>> getPayment(@PathVariable UUID paymentId) {
		MaithilPrincipal principal = currentUserProvider.getCurrentUser();
		PaymentResponse response = paymentService.getPayment(paymentId, principal.getUserId());

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.PAYMENT_FETCHED,
				MaithilConstants.PAYMENT_FETCHED_MESSAGE, response));
	}

	/**
	 * Get payment using orderId.
	 */
	@GetMapping("/order/{orderId}")
	public ResponseEntity<MaithilResponse<PaymentResponse>> getPaymentByOrder(@PathVariable UUID orderId) {
		MaithilPrincipal principal = currentUserProvider.getCurrentUser();
		PaymentResponse response = paymentService.getPaymentByOrder(orderId, principal.getUserId());

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.PAYMENT_FETCHED,
				MaithilConstants.PAYMENT_FETCHED_MESSAGE, response));
	}

	/**
	 * Razorpay Webhook.
	 */
//	@PostMapping("/webhook")
//	public ResponseEntity<Void> webhook(@RequestBody String payload,
//			@RequestHeader("X-Razorpay-Signature") String signature) {
//
//		paymentService.handleWebhook(payload, signature);
//
//		return ResponseEntity.ok().build();
//	}
	@PostMapping("/webhook")
	public ResponseEntity<Void> webhook(
	        @RequestBody String payload,
	        @RequestHeader(value = "X-Razorpay-Signature", required = false) String razorpaySignature,
	        @RequestHeader(value = "X-Signature", required = false) String gatewaySignature,
	        @RequestHeader(value = "X-Event-Id", required = false) String eventId,
	        @RequestHeader(value = "X-Event", required = false) String eventType) {

		System.out.println("Webhook received!");
	    System.out.println("Event: " + eventId);
	    System.out.println("Payload: " + payload);

	    if (gatewaySignature != null) {

	        paymentService.handleGatewayWebhook(
	                payload,
	                gatewaySignature,
	                eventId,
	                eventType
	        );

	    } else if (razorpaySignature != null) {

	        paymentService.handleWebhook(payload, razorpaySignature);

	    } else {
	        throw new SecurityException("Webhook signature missing");
	    }

	    return ResponseEntity.ok().build();
	}
	@Idempotent(ttlMinutes = 30)
	@PostMapping("/verify")
	public ResponseEntity<MaithilResponse<PaymentResponse>> verifyPayment(@Valid @RequestBody VerifyPaymentRequest request) {

		PaymentResponse response = paymentService.verifyPayment(request);

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.PAYMENT_VERIFIED,
				MaithilConstants.PAYMENT_VERIFIED_MESSAGE, response));
	}
}
