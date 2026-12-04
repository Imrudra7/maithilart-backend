package in.maithilart.payment.batch;

import com.razorpay.Payment;
import com.razorpay.RazorpayClient;
import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.payment.client.OrderClient;
import in.maithilart.payment.entity.PaymentTransaction;
import in.maithilart.payment.repository.PaymentTransactionRepository;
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

    public ReconcilePendingPaymentsJob(PaymentTransactionRepository paymentRepository,
                                       RazorpayClient razorpayClient,
                                       OrderClient orderClient) {
        this.paymentRepository = paymentRepository;
        this.razorpayClient = razorpayClient;
        this.orderClient = orderClient;
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int minAgeMinutes = BatchParamHelper.getInt(parameters, "minAgeMinutes", 10);
        int lookbackHours = BatchParamHelper.getInt(parameters, "lookbackHours", 24);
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
        int errors = 0;

        for (PaymentTransaction tx : pendingList) {
            if (!MaithilConstants.RAZORPAY.equalsIgnoreCase(tx.getPaymentProvider())
                    || tx.getProviderOrderId() == null || tx.getProviderOrderId().isBlank()) {
                continue;
            }
            try {
                List<Payment> payments = razorpayClient.orders.fetchPayments(tx.getProviderOrderId());
                for (Payment rp : payments) {
                    String status = rp.get("status");
                    if ("captured".equalsIgnoreCase(status)) {
                        if (!dryRun) {
                            tx.setProviderPaymentId(rp.get("id"));
                            tx.setStatus(MaithilConstants.PAYMENT_SUCCESS);
                            paymentRepository.save(tx);
                            orderClient.updateOrderStatus(tx.getOrderId(), String.valueOf(MaithilConstants.ORDER_CONFIRMED));
                        }
                        reconciledSuccess++;
                        break;
                    }
                }
            } catch (Exception ex) {
                errors++;
                log.warn("Failed reconciling Razorpay order [{}]: {}", tx.getProviderOrderId(), ex.getMessage());
            }
        }

        return BatchJobExecutionResult.ok(
                (dryRun ? "[DRY RUN] " : "") + "Checked " + pendingList.size() + " pending payments; reconciled=" + reconciledSuccess,
                reconciledSuccess,
                Map.of(
                        "checkedPendingCount", pendingList.size(),
                        "reconciledSuccess", reconciledSuccess,
                        "gatewayQueryErrors", errors,
                        "dryRun", dryRun
                )
        );
    }

    @Override
    public String getDescription() {
        return "Reconciles aged PAYMENT_PENDING transactions with Razorpay to catch missed webhooks/redirects";
    }
}
