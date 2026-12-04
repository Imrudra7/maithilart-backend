package in.maithilart.payment.batch;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.payment.entity.PaymentTransaction;
import in.maithilart.payment.repository.PaymentTransactionRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

@Component("expireStalePaymentAttemptsJob")
public class ExpireStalePaymentAttemptsJob implements MaithilBatchJob {

    private final PaymentTransactionRepository paymentRepository;

    public ExpireStalePaymentAttemptsJob(PaymentTransactionRepository paymentRepository) {
        this.paymentRepository = paymentRepository;
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int expiryMinutes = BatchParamHelper.getInt(parameters, "expiryMinutes", 45);
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", false);
        Instant cutoff = Instant.now().minus(expiryMinutes, ChronoUnit.MINUTES);

        List<PaymentTransaction> stale = paymentRepository.findAll().stream()
                .filter(p -> MaithilConstants.PAYMENT_PENDING.equalsIgnoreCase(p.getStatus()))
                .filter(p -> p.getCreatedAt() != null && p.getCreatedAt().isBefore(cutoff))
                .toList();

        if (!dryRun) {
            for (PaymentTransaction tx : stale) {
                tx.setStatus(MaithilConstants.PAYMENT_FAILED);
                tx.setFailureReason("Payment expired after " + expiryMinutes + " minutes without completion");
                paymentRepository.save(tx);
            }
        }

        return BatchJobExecutionResult.ok(
                (dryRun ? "[DRY RUN] Found " : "Expired ") + stale.size() + " stale pending payments",
                stale.size(),
                Map.of("expiryMinutes", expiryMinutes, "dryRun", dryRun)
        );
    }

    @Override
    public String getDescription() {
        return "Marks stale PAYMENT_PENDING transactions older than expiryMinutes (default 45) as PAYMENT_FAILED";
    }
}
