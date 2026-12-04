package in.maithilart.notification.batch;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.notification.entity.NotificationDelivery;
import in.maithilart.notification.repository.NotificationDeliveryRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Component("retryDeadLetterNotificationsJob")
public class RetryDeadLetterNotificationsJob implements MaithilBatchJob {

    private final NotificationDeliveryRepository deliveryRepository;

    public RetryDeadLetterNotificationsJob(NotificationDeliveryRepository deliveryRepository) {
        this.deliveryRepository = deliveryRepository;
    }

    @Override
    public String getDescription() {
        return "Re-queues DEAD_LETTER / FAILED notification deliveries back to PENDING with a fresh retry budget (params: maxItems=50, resetAttempts=true, dryRun=true).";
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int maxItems = Math.max(1, Math.min(BatchParamHelper.getInt(parameters, "maxItems", 50), 500));
        boolean resetAttempts = BatchParamHelper.getBoolean(parameters, "resetAttempts", true);
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", true);

        List<NotificationDelivery> deadLetters = deliveryRepository.findByStatus("DEAD_LETTER");
        int eligible = Math.min(deadLetters.size(), maxItems);
        int requeued = 0;

        if (!dryRun) {
            Instant now = Instant.now();
            for (int i = 0; i < eligible; i++) {
                NotificationDelivery d = deadLetters.get(i);
                d.setStatus(MaithilConstants.PENDING_STATUS);
                d.setNextRetryAt(now);
                d.setErrorMessage(null);
                if (resetAttempts) {
                    d.setAttemptCount(0);
                }
                deliveryRepository.save(d);
                requeued++;
            }
        }

        return BatchJobExecutionResult.ok(
                dryRun
                        ? String.format("Dry-run: found %d DEAD_LETTER notification deliveries (%d capped for requeue).", deadLetters.size(), eligible)
                        : String.format("Re-queued %d DEAD_LETTER notification deliveries to PENDING.", requeued),
                dryRun ? eligible : requeued,
                Map.of(
                        "dryRun", dryRun,
                        "totalDeadLetters", deadLetters.size(),
                        "eligibleForRequeue", eligible,
                        "requeuedCount", requeued
                ));
    }
}
