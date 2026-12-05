package in.maithilart.payment.batch;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.payment.entity.PaymentWebhookLog;
import in.maithilart.payment.repository.PaymentWebhookLogRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

@Component("purgeOldWebhookLogsJob")
public class PurgeOldWebhookLogsJob implements MaithilBatchJob {

    private final PaymentWebhookLogRepository webhookLogRepository;

    public PurgeOldWebhookLogsJob(PaymentWebhookLogRepository webhookLogRepository) {
        this.webhookLogRepository = webhookLogRepository;
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int retentionDays = Math.max(7, BatchParamHelper.getInt(parameters, "retentionDays", 90));
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", false);
        Instant cutoff = Instant.now().minus(retentionDays, ChronoUnit.DAYS);

        List<PaymentWebhookLog> oldLogs = webhookLogRepository.findByProcessedTrueAndReceivedAtBefore(cutoff);
        if (!dryRun && !oldLogs.isEmpty()) {
            webhookLogRepository.deleteAllInBatch(oldLogs);
        }

        return BatchJobExecutionResult.ok(
                (dryRun ? "[DRY RUN] Found " : "Purged ") + oldLogs.size() + " processed webhook logs older than " + retentionDays + "d",
                oldLogs.size(),
                Map.of("retentionDays", retentionDays, "dryRun", dryRun)
        );
    }

    @Override
    public String getDescription() {
        return "Purges processed payment webhook logs older than retentionDays (default 90)";
    }
}
