package in.maithilart.maithileventbus.batch;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.maithileventbus.entity.CommunicatorDelivery;
import in.maithilart.maithileventbus.repository.CommunicatorDeliveryRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

@Component("recoverStuckEventDeliveriesJob")
public class RecoverStuckEventDeliveriesJob implements MaithilBatchJob {

    private final CommunicatorDeliveryRepository deliveryRepository;

    public RecoverStuckEventDeliveriesJob(CommunicatorDeliveryRepository deliveryRepository) {
        this.deliveryRepository = deliveryRepository;
    }

    @Override
    public String getDescription() {
        return "Resets communicator event deliveries stuck in IN_PROGRESS beyond staleMinutes back to PENDING (params: staleMinutes=10, dryRun=false).";
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int staleMinutes = Math.max(1, BatchParamHelper.getInt(parameters, "staleMinutes", 10));
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", false);
        Instant staleThreshold = Instant.now().minus(staleMinutes, ChronoUnit.MINUTES);

        List<CommunicatorDelivery> stuck = deliveryRepository.findStuckInProgressDeliveries(staleThreshold);
        int recovered = 0;

        if (!dryRun) {
            Instant now = Instant.now();
            for (CommunicatorDelivery d : stuck) {
                d.setStatus("PENDING");
                d.setNextRetryAt(now);
                d.setErrorMessage("Recovered by batch job after IN_PROGRESS timeout (" + staleMinutes + "m)");
                deliveryRepository.save(d);
                recovered++;
            }
        }

        return BatchJobExecutionResult.ok(
                dryRun
                        ? String.format("Dry-run: found %d stuck IN_PROGRESS event deliveries.", stuck.size())
                        : String.format("Recovered %d stuck IN_PROGRESS event deliveries.", recovered),
                dryRun ? stuck.size() : recovered,
                Map.of(
                        "dryRun", dryRun,
                        "staleMinutes", staleMinutes,
                        "stuckFound", stuck.size(),
                        "recoveredCount", recovered
                ));
    }
}
