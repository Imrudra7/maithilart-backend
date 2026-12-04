package in.maithilart.payment.batch;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.payment.repository.PaymentTransactionRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;

@Component("paymentDiagnosticPingJob")
public class PaymentDiagnosticPingJob implements MaithilBatchJob {

    private final PaymentTransactionRepository paymentRepository;

    public PaymentDiagnosticPingJob(PaymentTransactionRepository paymentRepository) {
        this.paymentRepository = paymentRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        long total = paymentRepository.count();
        long pending = paymentRepository.countByStatus(MaithilConstants.PAYMENT_PENDING);
        long success = paymentRepository.countByStatus(MaithilConstants.PAYMENT_SUCCESS);

        return BatchJobExecutionResult.ok(
                "payment-service batch pipeline healthy (total=" + total + ", pending=" + pending + ", success=" + success + ")",
                total,
                Map.of(
                        "service", "payment-service",
                        "timestamp", Instant.now().toString(),
                        "totalTransactions", total,
                        "pendingTransactions", pending,
                        "successTransactions", success,
                        "receivedParameters", parameters != null ? parameters : Map.of()
                )
        );
    }

    @Override
    public String getDescription() {
        return "Read-only diagnostic/smoke-test job to verify batch-service to payment-service connectivity";
    }
}
