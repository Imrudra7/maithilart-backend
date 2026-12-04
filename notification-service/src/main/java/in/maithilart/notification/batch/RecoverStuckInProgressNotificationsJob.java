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
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

@Component("recoverStuckInProgressNotificationsJob")
public class RecoverStuckInProgressNotificationsJob implements MaithilBatchJob {

    private final NotificationDeliveryRepository deliveryRepository;

    public RecoverStuckInProgressNotificationsJob(NotificationDeliveryRepository deliveryRepository) {
        this.deliveryRepository = deliveryRepository;
    }

    @Override
    public String getDescription() {
        return "Recovers notification deliveries stuck in IN_PROGRESS beyond staleMinutes back to PENDING (params: staleMinutes=15, dryRun=false).";
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int staleMinutes = Math.max(1, BatchParamHelper.getInt(parameters, "staleMinutes", 15));
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", false);
        Instant staleBefore = Instant.now().minus(staleMinutes, ChronoUnit.MINUTES);

        List<NotificationDelivery> stuck = deliveryRepository.findStuckInProgress(staleBefore);
        int recovered = 0;

        if (!dryRun) {
            Instant now = Instant.now();
            for (NotificationDelivery d : stuck) {
                d.setStatus(MaithilConstants.PENDING_STATUS);
                d.setNextRetryAt(now);
                d.setErrorMessage("Recovered by batch job after IN_PROGRESS timeout (" + staleMinutes + "m)");
                deliveryRepository.save(d);
                recovered++;
            }
        }

        return BatchJobExecutionResult.ok(
                dryRun
                        ? String.format("Dry-run: found %d stuck IN_PROGRESS notification deliveries.", stuck.size())
                        : String.format("Recovered %d stuck IN_PROGRESS notification deliveries.", recovered),
                dryRun ? stuck.size() : recovered,
                Map.of(
                        "dryRun", dryRun,
                        "staleMinutes", staleMinutes,
                        "stuckFound", stuck.size(),
                        "recoveredCount", recovered
                ));
    }
}
