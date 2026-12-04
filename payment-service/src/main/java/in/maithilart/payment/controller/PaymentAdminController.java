package in.maithilart.payment.controller;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.payment.dto.PaymentAdminStatsResponse;
import in.maithilart.payment.dto.PaymentResponse;
import in.maithilart.payment.service.PaymentAdminService;


@RestController
@RequestMapping("/payment/api/admin")
public class PaymentAdminController {

	private final PaymentAdminService paymentAdminService;

	public PaymentAdminController(PaymentAdminService paymentAdminService) {
		this.paymentAdminService = paymentAdminService;
	}

	@GetMapping
	public ResponseEntity<MaithilResponse<Page<PaymentResponse>>> getPayments(
			@RequestParam(required = false) String status,
			@RequestParam(required = false) String query,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			@RequestParam(defaultValue = "createdAt") String sortBy,
			@RequestParam(defaultValue = "desc") String direction) {
		return ResponseEntity.ok(MaithilResponse.success("PAYMENTS_FETCHED",
				"Payments fetched successfully",
				paymentAdminService.findPayments(status, query, page, size, sortBy, direction)));
	}

	@GetMapping("/stats")
	public ResponseEntity<MaithilResponse<PaymentAdminStatsResponse>> getStats() {
		return ResponseEntity.ok(MaithilResponse.success("PAYMENT_STATS_FETCHED",
				"Payment stats fetched successfully",
				paymentAdminService.stats()));
	}

	@GetMapping("/{paymentId}")
	public ResponseEntity<MaithilResponse<PaymentResponse>> getPayment(@PathVariable UUID paymentId) {
		return ResponseEntity.ok(MaithilResponse.success("PAYMENT_FETCHED",
				"Payment fetched successfully",
				paymentAdminService.findPayment(paymentId)));
	}

	@GetMapping("/provider-payment/{providerPaymentId}")
	public ResponseEntity<MaithilResponse<PaymentResponse>> getPaymentByProviderPaymentId(
			@PathVariable String providerPaymentId) {
		return ResponseEntity.ok(MaithilResponse.success("PAYMENT_FETCHED",
				"Payment fetched successfully",
				paymentAdminService.findByProviderPaymentId(providerPaymentId)));
	}

	@PostMapping("/{paymentId}/refund")
	public ResponseEntity<MaithilResponse<PaymentResponse>> refundPayment(
			@PathVariable UUID paymentId,
			@RequestBody(required = false) Map<String, Object> body) {
		BigDecimal amount = null;
		String reason = null;
		if (body != null) {
			Object rawAmount = body.get("amount");
			if (rawAmount != null && !String.valueOf(rawAmount).isBlank()) {
				amount = new BigDecimal(String.valueOf(rawAmount));
			}
			Object rawReason = body.get("reason");
			if (rawReason != null) {
				reason = String.valueOf(rawReason);
			}
		}
		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.PAYMENT_REFUNDED_EVENT,
				"Payment refunded successfully",
				paymentAdminService.refundPayment(paymentId, amount, reason)));
	}
}
