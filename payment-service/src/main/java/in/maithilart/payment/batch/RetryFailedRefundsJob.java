package in.maithilart.payment.batch;

import com.razorpay.RazorpayClient;
import com.razorpay.Refund;
import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.payment.entity.PaymentRefund;
import in.maithilart.payment.entity.PaymentTransaction;
import in.maithilart.payment.repository.PaymentRefundRepository;
import in.maithilart.payment.repository.PaymentTransactionRepository;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component("retryFailedRefundsJob")
public class RetryFailedRefundsJob implements MaithilBatchJob {

    private static final Logger log = LoggerFactory.getLogger(RetryFailedRefundsJob.class);
    private static final Pattern ATTEMPTS_PATTERN = Pattern.compile("\\[attempts=(\\d+)]");

    private final PaymentRefundRepository refundRepository;
    private final PaymentTransactionRepository paymentRepository;
    private final RazorpayClient razorpayClient;

    public RetryFailedRefundsJob(PaymentRefundRepository refundRepository,
                                 PaymentTransactionRepository paymentRepository,
                                 RazorpayClient razorpayClient) {
        this.refundRepository = refundRepository;
        this.paymentRepository = paymentRepository;
        this.razorpayClient = razorpayClient;
    }

    private int extractAttempts(String reason) {
        if (reason == null || reason.isBlank()) {
            return 0;
        }
        Matcher m = ATTEMPTS_PATTERN.matcher(reason);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    private String withAttempts(String reason, int attempts) {
        String base = reason == null ? "" : ATTEMPTS_PATTERN.matcher(reason).replaceAll("").trim();
        String marker = "[attempts=" + attempts + "]";
        return base.isEmpty() ? marker : (base + " " + marker);
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", false);
        int maxAttempts = Math.max(1, BatchParamHelper.getInt(parameters, "maxAttempts", 5));
        List<PaymentRefund> retryable = refundRepository.findByStatusIn(List.of("PENDING", "FAILED"));

        int processed = 0;
        int failed = 0;
        int deadLettered = 0;

        if (!dryRun) {
            for (PaymentRefund refund : retryable) {
                int attempts = extractAttempts(refund.getReason()) + 1;
                try {
                    PaymentTransaction tx = paymentRepository.findById(refund.getPaymentId()).orElse(null);
                    if (tx == null || tx.getProviderPaymentId() == null || tx.getProviderPaymentId().isBlank()) {
                        if (attempts >= maxAttempts) {
                            refund.setStatus("MANUAL_REVIEW_REQUIRED");
                            deadLettered++;
                        }
                        refund.setReason(withAttempts(refund.getReason(), attempts));
                        refundRepository.save(refund);
                        failed++;
                        continue;
                    }
                    JSONObject req = new JSONObject();
                    req.put("amount", refund.getAmount().multiply(BigDecimal.valueOf(100)).longValue());
                    Refund rpRefund = razorpayClient.payments.refund(tx.getProviderPaymentId(), req);
                    refund.setProviderRefundId(rpRefund.get("id"));
                    refund.setStatus("PROCESSED");
                    refund.setReason(withAttempts(refund.getReason(), attempts));
                    refundRepository.save(refund);
                    processed++;
                } catch (Exception ex) {
                    failed++;
                    if (attempts >= maxAttempts) {
                        refund.setStatus("MANUAL_REVIEW_REQUIRED");
                        deadLettered++;
                    }
                    refund.setReason(withAttempts(refund.getReason(), attempts));
                    refundRepository.save(refund);
                    log.warn("Refund retry failed for [{}] (attempt {}/{}): {}",
                            refund.getRefundId(), attempts, maxAttempts, ex.getMessage());
                }
            }
        }

        return BatchJobExecutionResult.ok(
                (dryRun ? "[DRY RUN] Found " : "Processed ") + (dryRun ? retryable.size() : processed)
                        + " refunds (failed=" + failed + ", manualReview=" + deadLettered + ")",
                dryRun ? retryable.size() : processed,
                Map.of(
                        "candidates", retryable.size(),
                        "maxAttempts", maxAttempts,
                        "processed", processed,
                        "failed", failed,
                        "deadLettered", deadLettered,
                        "dryRun", dryRun
                )
        );
    }

    @Override
    public String getDescription() {
        return "Retries PENDING or FAILED payment refunds against Razorpay up to maxAttempts before escalating to MANUAL_REVIEW_REQUIRED";
    }
}
