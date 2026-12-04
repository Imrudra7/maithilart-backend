package in.maithilart.notification.batch;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.notification.repository.NotificationDeliveryRepository;
import in.maithilart.notification.repository.NotificationRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

@Component("purgeOldNotificationLogsJob")
public class PurgeOldNotificationLogsJob implements MaithilBatchJob {

    private final NotificationDeliveryRepository deliveryRepository;
    private final NotificationRepository notificationRepository;

    public PurgeOldNotificationLogsJob(NotificationDeliveryRepository deliveryRepository,
                                       NotificationRepository notificationRepository) {
        this.deliveryRepository = deliveryRepository;
        this.notificationRepository = notificationRepository;
    }

    @Override
    public String getDescription() {
        return "Purges successful notification deliveries and processed parent records older than retentionDays (params: retentionDays=60).";
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int retentionDays = Math.max(7, BatchParamHelper.getInt(parameters, "retentionDays", 60));
        Instant cutoff = Instant.now().minus(retentionDays, ChronoUnit.DAYS);

        int deletedDeliveries = deliveryRepository.purgeSuccessfulBefore(cutoff);
        int deletedNotifications = notificationRepository.purgeOrphanProcessedBefore(cutoff);
        int total = deletedDeliveries + deletedNotifications;

        return BatchJobExecutionResult.ok(
                String.format("Purged %d notification deliveries and %d processed notification records older than %d days.",
                        deletedDeliveries, deletedNotifications, retentionDays),
                total,
                Map.of(
                        "retentionDays", retentionDays,
                        "cutoff", cutoff.toString(),
                        "deletedDeliveries", deletedDeliveries,
                        "deletedNotifications", deletedNotifications
                ));
    }
}
