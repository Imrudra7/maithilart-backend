package in.maithilart.payment.service;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.exception.MaithilException;
import in.maithilart.payment.dto.PaymentAdminStatsResponse;
import in.maithilart.payment.dto.PaymentResponse;
import in.maithilart.payment.entity.PaymentRefund;
import in.maithilart.payment.entity.PaymentTransaction;
import in.maithilart.payment.repository.PaymentRefundRepository;
import in.maithilart.payment.repository.PaymentTransactionRepository;
import in.maithilart.payment.util.PaymentEventBridge;
import in.maithilart.payment.util.PaymentEventMetadataProvider;
import jakarta.persistence.criteria.Predicate;

@Service
public class PaymentAdminService {

	private final PaymentTransactionRepository paymentTransactionRepository;
	private final PaymentRefundRepository paymentRefundRepository;
	private final PaymentEventBridge paymentEventBridge;
	private final PaymentEventMetadataProvider eventMetadataProvider;
	private final Executor dbReadExecutor;

	@Autowired
	public PaymentAdminService(
			PaymentTransactionRepository paymentTransactionRepository,
			PaymentRefundRepository paymentRefundRepository,
			PaymentEventBridge paymentEventBridge,
			PaymentEventMetadataProvider eventMetadataProvider,
			@Qualifier("maithilDbReadExecutor") Executor dbReadExecutor) {
		this.paymentTransactionRepository = paymentTransactionRepository;
		this.paymentRefundRepository = paymentRefundRepository;
		this.paymentEventBridge = paymentEventBridge;
		this.eventMetadataProvider = eventMetadataProvider;
		this.dbReadExecutor = dbReadExecutor != null ? dbReadExecutor : Runnable::run;
	}

	public Page<PaymentResponse> findPayments(String status, String query, int page, int size, String sortBy,
			String direction) {
		Pageable pageable = pageable(page, size, sortBy, direction);
		return paymentTransactionRepository.findAll(specification(status, query), pageable).map(this::map);
	}

	public PaymentResponse findPayment(UUID paymentId) {
		return paymentTransactionRepository.findById(paymentId)
				.map(this::map)
				.orElseThrow(() -> new MaithilException(MaithilConstants.PAYMENT_NOT_FOUND, "Payment not found"));
	}

	public PaymentResponse findByProviderPaymentId(String providerPaymentId) {
		return paymentTransactionRepository.findByProviderPaymentId(providerPaymentId)
				.map(this::map)
				.orElseThrow(() -> new MaithilException(MaithilConstants.PAYMENT_NOT_FOUND, "Payment not found"));
	}

	public PaymentAdminStatsResponse stats() {
		var fTotal = CompletableFuture.supplyAsync(paymentTransactionRepository::count, dbReadExecutor);
		var fSuccess = CompletableFuture.supplyAsync(
				() -> paymentTransactionRepository.countByStatus(MaithilConstants.PAYMENT_SUCCESS), dbReadExecutor);
		var fPending = CompletableFuture.supplyAsync(
				() -> paymentTransactionRepository.countByStatus(MaithilConstants.PAYMENT_PENDING), dbReadExecutor);
		var fFailed = CompletableFuture.supplyAsync(
				() -> paymentTransactionRepository.countByStatus(MaithilConstants.PAYMENT_FAILED), dbReadExecutor);
		var fTotalAmount = CompletableFuture.supplyAsync(
				() -> paymentTransactionRepository.sumAmountByStatus(MaithilConstants.PAYMENT_SUCCESS), dbReadExecutor);

		CompletableFuture.allOf(fTotal, fSuccess, fPending, fFailed, fTotalAmount).join();

		PaymentAdminStatsResponse response = new PaymentAdminStatsResponse();
		response.setTotalPayments(fTotal.join());
		response.setSuccessPayments(fSuccess.join());
		response.setPendingPayments(fPending.join());
		response.setFailedPayments(fFailed.join());
		BigDecimal sum = fTotalAmount.join();
		response.setTotalAmount(sum != null ? sum : BigDecimal.ZERO);
		return response;
	}

	@org.springframework.transaction.annotation.Transactional
	public PaymentResponse refundPayment(UUID paymentId, BigDecimal amount, String reason) {
		PaymentTransaction payment = paymentTransactionRepository.findLockedByPaymentId(paymentId)
				.orElseThrow(() -> new MaithilException(MaithilConstants.PAYMENT_NOT_FOUND, "Payment not found"));

		if (!MaithilConstants.PAYMENT_SUCCESS.equals(payment.getStatus())) {
			throw new MaithilException(MaithilConstants.INVALID_REQUEST,
					"Only successful payments can be refunded");
		}

		BigDecimal alreadyRefunded = paymentRefundRepository.findByPaymentId(paymentId).stream()
				.filter(r -> !"FAILED".equalsIgnoreCase(r.getStatus()))
				.map(PaymentRefund::getAmount)
				.filter(a -> a != null)
				.reduce(BigDecimal.ZERO, BigDecimal::add);

		BigDecimal remainingRefundable = payment.getAmount().subtract(alreadyRefunded);
		if (remainingRefundable.compareTo(BigDecimal.ZERO) <= 0) {
			throw new MaithilException(MaithilConstants.INVALID_REQUEST,
					"Payment has already been fully refunded");
		}

		BigDecimal refundAmount = (amount != null && amount.compareTo(BigDecimal.ZERO) > 0)
				? amount
				: remainingRefundable;
		if (refundAmount.compareTo(remainingRefundable) > 0) {
			throw new MaithilException(MaithilConstants.INVALID_REQUEST,
					"Refund amount exceeds remaining refundable balance");
		}

		PaymentRefund refund = new PaymentRefund();
		refund.setRefundId(UUID.randomUUID());
		refund.setPaymentId(payment.getPaymentId());
		refund.setAmount(refundAmount);
		refund.setStatus(MaithilConstants.ORDER_STATUS_REFUNDED);
		refund.setReason(StringUtils.hasText(reason) ? reason.trim() : "Customer order refund");
		paymentRefundRepository.save(refund);

		if (alreadyRefunded.add(refundAmount).compareTo(payment.getAmount()) >= 0) {
			payment.setStatus(MaithilConstants.ORDER_STATUS_REFUNDED);
			paymentTransactionRepository.save(payment);
		}

		eventMetadataProvider.getEventMetadata().put("userId", payment.getUserId().toString());
		eventMetadataProvider.getEventMetadata().put("refundId", refund.getRefundId().toString());
		eventMetadataProvider.getEventMetadata().put("refundAmount", refundAmount.toPlainString());
		eventMetadataProvider.getEventMetadata().put("reason", refund.getReason());
		eventMetadataProvider.getEventMetadata().put("IDEMPOTENCY-VALUE",
				"REFUND-" + refund.getRefundId());

		PaymentResponse response = map(payment);
		paymentEventBridge.publishPaymentRefunded(response);
		return response;
	}

	private Specification<PaymentTransaction> specification(String status, String query) {
		return (root, cq, cb) -> {
			Predicate predicate = cb.conjunction();

			if (StringUtils.hasText(status) && !"ALL".equalsIgnoreCase(status)) {
				predicate = cb.and(predicate, cb.equal(root.get("status"), status));
			}

			if (StringUtils.hasText(query)) {
				String trimmed = query.trim();
				String like = "%" + trimmed.toLowerCase(Locale.ROOT) + "%";
				Predicate textPredicate = cb.or(
						cb.like(cb.lower(root.get("paymentProvider")), like),
						cb.like(cb.lower(root.get("paymentMethod")), like),
						cb.like(cb.lower(root.get("currency")), like),
						cb.like(cb.lower(root.get("status")), like),
						cb.like(cb.lower(root.get("providerOrderId")), like),
						cb.like(cb.lower(root.get("providerPaymentId")), like),
						cb.like(cb.lower(root.get("failureReason")), like));

				Optional<UUID> uuid = parseUuid(trimmed);
				if (uuid.isPresent()) {
					UUID value = uuid.get();
					textPredicate = cb.or(textPredicate,
							cb.equal(root.get("paymentId"), value),
							cb.equal(root.get("orderId"), value),
							cb.equal(root.get("userId"), value));
				}

				predicate = cb.and(predicate, textPredicate);
			}

			return predicate;
		};
	}

	private Pageable pageable(int page, int size, String sortBy, String direction) {
		int safePage = Math.max(page, 0);
		int safeSize = Math.min(Math.max(size, 1), 100);
		String safeSort = StringUtils.hasText(sortBy) ? sortBy : "createdAt";
		Sort sort = Sort.by("asc".equalsIgnoreCase(direction) ? Sort.Direction.ASC : Sort.Direction.DESC, safeSort);
		return PageRequest.of(safePage, safeSize, sort);
	}

	private Optional<UUID> parseUuid(String value) {
		try {
			return Optional.of(UUID.fromString(value));
		} catch (IllegalArgumentException ex) {
			return Optional.empty();
		}
	}

	private PaymentResponse map(PaymentTransaction payment) {
		PaymentResponse response = new PaymentResponse();
		response.setPaymentId(payment.getPaymentId());
		response.setOrderId(payment.getOrderId());
		response.setUserId(payment.getUserId());
		response.setAmount(payment.getAmount());
		response.setCurrency(payment.getCurrency());
		response.setGateway(payment.getPaymentProvider());
		response.setGatewayOrderId(payment.getProviderOrderId());
		response.setGatewayPaymentId(payment.getProviderPaymentId());
		response.setStatus(payment.getStatus());
		response.setCreatedAt(payment.getCreatedAt());
		response.setUpdatedAt(payment.getUpdatedAt());
		return response;
	}
}
