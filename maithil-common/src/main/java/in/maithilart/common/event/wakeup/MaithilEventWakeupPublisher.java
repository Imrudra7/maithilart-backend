package in.maithilart.common.event.wakeup;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import in.maithilart.common.constants.MaithilConstants;

/**
 * Publishes lightweight Redis Pub/Sub wakeup pings AFTER DB transaction commit
 * so consumers process new events in <10ms instead of waiting for @Scheduled polling.
 */
public class MaithilEventWakeupPublisher {

    private static final Logger log = LoggerFactory.getLogger(MaithilEventWakeupPublisher.class);

    private final StringRedisTemplate redisTemplate;

    public MaithilEventWakeupPublisher(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public void notifyEventPublished(String eventType) {
        sendAfterCommit(MaithilConstants.EVENT_PUBLISH_WAKEUP_CHANNEL, eventType != null ? eventType : "EVENT");
    }

    public void notifyDeliveryReady(String target) {
        sendAfterCommit(MaithilConstants.EVENT_DELIVERY_WAKEUP_CHANNEL, target != null ? target : "DELIVERY");
    }

    private void sendAfterCommit(String channel, String payload) {
        if (redisTemplate == null) {
            return;
        }
        Runnable task = () -> {
            try {
                redisTemplate.convertAndSend(channel, payload);
            } catch (Exception ex) {
                log.debug("Redis wakeup ping skipped on channel={}: {}", channel, ex.getMessage());
            }
        };

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }
}
