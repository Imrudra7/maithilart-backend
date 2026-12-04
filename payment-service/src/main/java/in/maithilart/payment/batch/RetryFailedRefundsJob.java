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

@Component("retryFailedRefundsJob")
public class RetryFailedRefundsJob implements MaithilBatchJob {

    private static final Logger log = LoggerFactory.getLogger(RetryFailedRefundsJob.class);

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

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", false);
        List<PaymentRefund> retryable = refundRepository.findByStatusIn(List.of("PENDING", "FAILED"));

        int processed = 0;
        int failed = 0;

        if (!dryRun) {
            for (PaymentRefund refund : retryable) {
                try {
                    PaymentTransaction tx = paymentRepository.findById(refund.getPaymentId()).orElse(null);
                    if (tx == null || tx.getProviderPaymentId() == null || tx.getProviderPaymentId().isBlank()) {
                        failed++;
                        continue;
                    }
                    JSONObject req = new JSONObject();
                    req.put("amount", refund.getAmount().multiply(BigDecimal.valueOf(100)).intValue());
                    Refund rpRefund = razorpayClient.payments.refund(tx.getProviderPaymentId(), req);
                    refund.setProviderRefundId(rpRefund.get("id"));
                    refund.setStatus("PROCESSED");
                    refundRepository.save(refund);
                    processed++;
                } catch (Exception ex) {
                    failed++;
                    log.warn("Refund retry failed for [{}]: {}", refund.getRefundId(), ex.getMessage());
                }
            }
        }

        return BatchJobExecutionResult.ok(
                (dryRun ? "[DRY RUN] Found " : "Processed ") + (dryRun ? retryable.size() : processed) + " refunds",
                dryRun ? retryable.size() : processed,
                Map.of("candidates", retryable.size(), "processed", processed, "failed", failed, "dryRun", dryRun)
        );
    }

    @Override
    public String getDescription() {
        return "Retries PENDING or FAILED payment refunds against Razorpay";
    }
}
