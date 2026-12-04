package in.maithilart.maithileventbus.batch;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.maithileventbus.repository.CommunicatorDeliveryRepository;
import in.maithilart.maithileventbus.repository.CommunicatorEventRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

@Component("purgeProcessedEventsJob")
public class PurgeProcessedEventsJob implements MaithilBatchJob {

    private final CommunicatorDeliveryRepository deliveryRepository;
    private final CommunicatorEventRepository eventRepository;

    public PurgeProcessedEventsJob(CommunicatorDeliveryRepository deliveryRepository,
                                   CommunicatorEventRepository eventRepository) {
        this.deliveryRepository = deliveryRepository;
        this.eventRepository = eventRepository;
    }

    @Override
    public String getDescription() {
        return "Purges successful eventbus deliveries and dispatched parent events older than retentionDays (params: retentionDays=45).";
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int retentionDays = Math.max(7, BatchParamHelper.getInt(parameters, "retentionDays", 45));
        Instant cutoff = Instant.now().minus(retentionDays, ChronoUnit.DAYS);

        int deletedDeliveries = deliveryRepository.purgeSuccessfulBefore(cutoff);
        int deletedEvents = eventRepository.purgeCompletedEventsWithoutDeliveries(cutoff);
        int total = deletedDeliveries + deletedEvents;

        return BatchJobExecutionResult.ok(
                String.format("Purged %d successful event deliveries and %d completed events older than %d days.",
                        deletedDeliveries, deletedEvents, retentionDays),
                total,
                Map.of(
                        "retentionDays", retentionDays,
                        "cutoff", cutoff.toString(),
                        "deletedDeliveries", deletedDeliveries,
                        "deletedEvents", deletedEvents
                ));
    }
}
