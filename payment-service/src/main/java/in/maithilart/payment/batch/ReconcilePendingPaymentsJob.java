package in.maithilart.payment.batch;

import com.razorpay.Payment;
import com.razorpay.RazorpayClient;
import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.payment.client.CartClient;
import in.maithilart.payment.client.OrderClient;
import in.maithilart.payment.client.dto.OrderResponse;
import in.maithilart.payment.dto.PaymentResponse;
import in.maithilart.payment.entity.PaymentTransaction;
import in.maithilart.payment.repository.PaymentTransactionRepository;
import in.maithilart.payment.util.PaymentEventBridge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

@Component("reconcilePendingPaymentsJob")
public class ReconcilePendingPaymentsJob implements MaithilBatchJob {

    private static final Logger log = LoggerFactory.getLogger(ReconcilePendingPaymentsJob.class);

    private final PaymentTransactionRepository paymentRepository;
    private final RazorpayClient razorpayClient;
    private final OrderClient orderClient;
    private final CartClient cartClient;
    private final PaymentEventBridge paymentEventBridge;

    public ReconcilePendingPaymentsJob(PaymentTransactionRepository paymentRepository,
                                       RazorpayClient razorpayClient,
                                       OrderClient orderClient,
                                       CartClient cartClient,
                                       PaymentEventBridge paymentEventBridge) {
        this.paymentRepository = paymentRepository;
        this.razorpayClient = razorpayClient;
        this.orderClient = orderClient;
        this.cartClient = cartClient;
        this.paymentEventBridge = paymentEventBridge;
    }

    private PaymentResponse toResponse(PaymentTransaction tx) {
        PaymentResponse resp = new PaymentResponse();
        resp.setPaymentId(tx.getPaymentId());
        resp.setOrderId(tx.getOrderId());
        resp.setUserId(tx.getUserId());
        resp.setStatus(tx.getStatus());
        resp.setAmount(tx.getAmount());
        resp.setCurrency(tx.getCurrency());
        resp.setGateway(tx.getPaymentProvider());
        resp.setGatewayOrderId(tx.getProviderOrderId());
        resp.setGatewayPaymentId(tx.getProviderPaymentId());
        resp.setCreatedAt(tx.getCreatedAt());
        resp.setUpdatedAt(tx.getUpdatedAt());
        return resp;
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int minAgeMinutes = Math.max(1, BatchParamHelper.getIntAny(
                parameters, 10, "olderThanMinutes", "minAgeMinutes"));
        int lookbackHours = Math.max(1, BatchParamHelper.getInt(parameters, "lookbackHours", 24));
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", false);

        Instant now = Instant.now();
        Instant latestAllowed = now.minus(minAgeMinutes, ChronoUnit.MINUTES);
        Instant oldestAllowed = now.minus(lookbackHours, ChronoUnit.HOURS);

        List<PaymentTransaction> pendingList = paymentRepository.findAll().stream()
                .filter(p -> MaithilConstants.PAYMENT_PENDING.equalsIgnoreCase(p.getStatus()))
                .filter(p -> p.getCreatedAt() != null
                        && p.getCreatedAt().isBefore(latestAllowed)
                        && !p.getCreatedAt().isBefore(oldestAllowed))
                .toList();

        int reconciledSuccess = 0;
        int cancelledConflictCount = 0;
        int errors = 0;

        for (PaymentTransaction candidate : pendingList) {
            if (!MaithilConstants.RAZORPAY.equalsIgnoreCase(candidate.getPaymentProvider())
                    || candidate.getProviderOrderId() == null || candidate.getProviderOrderId().isBlank()) {
                continue;
            }
            try {
                List<Payment> payments = razorpayClient.orders.fetchPayments(candidate.getProviderOrderId());
                for (Payment rp : payments) {
                    String status = rp.get("status");
                    if ("captured".equalsIgnoreCase(status)) {
                        if (!dryRun) {
                            PaymentTransaction locked = paymentRepository
                                    .findLockedByPaymentId(candidate.getPaymentId()).orElse(null);
                            if (locked == null
                                    || !MaithilConstants.PAYMENT_PENDING.equalsIgnoreCase(locked.getStatus())) {
                                break;
                            }
                            MaithilResponse<OrderResponse> orderResp = orderClient.getOrder(locked.getOrderId());
                            if (orderResp != null && orderResp.getData() != null
                                    && MaithilConstants.ORDER_CANCELLED.equalsIgnoreCase(orderResp.getData().getStatus())) {
                                cancelledConflictCount++;
                                locked.setProviderPaymentId(rp.get("id"));
                                locked.setFailureReason("LATE_CAPTURE_ON_CANCELLED_ORDER: refund required");
                                paymentRepository.save(locked);
                                log.warn("Captured Razorpay payment [{}] for already cancelled order [{}]; manual refund/review flagged",
                                        rp.get("id"), locked.getOrderId());
                                break;
                            }
                            locked.setProviderPaymentId(rp.get("id"));
                            locked.setStatus(MaithilConstants.PAYMENT_SUCCESS);
                            PaymentTransaction saved = paymentRepository.save(locked);
                            orderClient.updateOrderStatus(saved.getOrderId(),
                                    String.valueOf(MaithilConstants.ORDER_CONFIRMED),
                                    MaithilConstants.PAYMENT_SUCCESS);
                            if (saved.getUserId() != null) {
                                try {
                                    cartClient.clearCart(saved.getUserId().toString());
                                } catch (Exception cartEx) {
                                    log.warn("Cart clear skipped during payment reconciliation for userId={}: {}",
                                            saved.getUserId(), cartEx.getMessage());
                                }
                            }
                            paymentEventBridge.publishPaymentSuccess(toResponse(saved));
                        }
                        reconciledSuccess++;
                        break;
                    }
                }
            } catch (Exception ex) {
                errors++;
                log.warn("Failed reconciling Razorpay order [{}]: {}", candidate.getProviderOrderId(), ex.getMessage());
            }
        }

        return BatchJobExecutionResult.ok(
                (dryRun ? "[DRY RUN] " : "") + "Checked " + pendingList.size()
                        + " pending payments; reconciled=" + reconciledSuccess
                        + (cancelledConflictCount > 0 ? ", cancelledOrderConflicts=" + cancelledConflictCount : ""),
                reconciledSuccess,
                Map.of(
                        "olderThanMinutes", minAgeMinutes,
                        "minAgeMinutes", minAgeMinutes,
                        "checkedPendingCount", pendingList.size(),
                        "reconciledSuccess", reconciledSuccess,
                        "cancelledOrderConflicts", cancelledConflictCount,
                        "gatewayQueryErrors", errors,
                        "dryRun", dryRun
                )
        );
    }

    @Override
    public String getDescription() {
        return "Reconciles aged PAYMENT_PENDING transactions with Razorpay, flags late captures on cancelled orders, and publishes PAYMENT_SUCCESS";
    }
}
