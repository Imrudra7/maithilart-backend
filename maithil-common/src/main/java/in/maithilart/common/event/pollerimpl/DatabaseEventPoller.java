package in.maithilart.common.event.pollerimpl;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.db.DatabaseExecutor;
import in.maithilart.common.dto.DeliveryRecord;
import in.maithilart.common.dto.NotificationDeliveryRecord;
import in.maithilart.common.event.mapper.DeliveryRecordRowMapper;
import in.maithilart.common.event.mapper.NotificationDeliveryMapper;
import in.maithilart.common.event.poller.MaithilEventPoller;

public class DatabaseEventPoller implements MaithilEventPoller {

    private final DatabaseExecutor databaseExecutor;
    private final DeliveryRecordRowMapper rowMapper = new DeliveryRecordRowMapper();
    private final NotificationDeliveryMapper notifyMapper = new NotificationDeliveryMapper();

    public DatabaseEventPoller(DatabaseExecutor databaseExecutor) {
        this.databaseExecutor = databaseExecutor;
    }

    @Override
    @Transactional
    public List<DeliveryRecord> pollPendingDeliveries(String subscriberName, int batchSize) {
        List<DeliveryRecord> records = databaseExecutor.query(MaithilConstants.POLL_PENDING_DELIVERY_QUERY, rowMapper,
                subscriberName, batchSize);

        if (!records.isEmpty()) {
            markBatchInProgress("communicator.delivery",
                    records.stream().map(DeliveryRecord::getDeliveryId).toList());
        }
        return records;
    }

    @Override
    @Transactional
    public List<NotificationDeliveryRecord> pollPendingNotificationDeliveries(int batchSize) {
        List<NotificationDeliveryRecord> records = databaseExecutor.query(
                MaithilConstants.POLL_PENDING_NOTIFICATION_DELIVERY_QUERY, notifyMapper,
                java.sql.Timestamp.from(Instant.now()), batchSize);

        if (!records.isEmpty()) {
            markBatchInProgress("notification.notification_delivery",
                    records.stream().map(NotificationDeliveryRecord::getDeliveryId).toList());
        }
        return records;
    }

    private void markBatchInProgress(String tableName, List<UUID> deliveryIds) {
        if (deliveryIds == null || deliveryIds.isEmpty()) {
            return;
        }
        StringBuilder placeholders = new StringBuilder();
        Object[] params = new Object[deliveryIds.size() + 1];
        params[0] = Timestamp.from(Instant.now());
        for (int i = 0; i < deliveryIds.size(); i++) {
            if (i > 0) {
                placeholders.append(",");
            }
            placeholders.append("?");
            params[i + 1] = deliveryIds.get(i);
        }
        String sql = "UPDATE " + tableName
                + " SET status = 'IN_PROGRESS', last_attempted_at = ? WHERE delivery_id IN ("
                + placeholders + ")";
        databaseExecutor.update(sql, params);
    }

    @Override
    public void markSuccess(UUID deliveryId) {
        databaseExecutor.update(MaithilConstants.MARK_DELIVERY_SUCCESS_QUERY, Timestamp.from(Instant.now()),
                deliveryId);
    }

    @Override
    public void markNotificationDeliverySuccess(UUID deliveryId, String providerMesageId) {
        Timestamp now = Timestamp.from(Instant.now());
        databaseExecutor.update(MaithilConstants.MARK_NOTIFICATION_DELIVERY_SUCCESS_QUERY, now,
                providerMesageId, deliveryId);
        databaseExecutor.update(MaithilConstants.MARK_NOTIFICATION_SUCCESS_QUERY, now, now, deliveryId);
    }

    @Override
    public void markFailed(DeliveryRecord record, String errorMessage, Exception e) {
        long backoffSeconds = 30L * (long) Math.pow(2, record.getAttemptCount());
        Instant nextRetry = Instant.now().plusSeconds(backoffSeconds);

        databaseExecutor.update(MaithilConstants.MARK_DELIVERY_FAILED_QUERY, errorMessage + "::" + e.getCause(),
                Timestamp.from(nextRetry), record.getDeliveryId());
    }

    @Override
    public void markNotificationDeliveryFailed(NotificationDeliveryRecord record, String errorMessage, Exception e) {
        long backoffSeconds = 30L * (long) Math.pow(2, record.getAttemptCount());
        Instant nextRetry = Instant.now().plusSeconds(backoffSeconds);

        databaseExecutor.update(MaithilConstants.MARK_NOTIFICATION_DELIVERY_FAILED_QUERY,
                errorMessage + "::" + e.getCause(), Timestamp.from(nextRetry), record.getDeliveryId());
        databaseExecutor.update(MaithilConstants.MARK_NOTIFICATION_FAILED_IF_DEAD_LETTER_QUERY,
                Timestamp.from(Instant.now()), record.getNotificationId());
    }
}
