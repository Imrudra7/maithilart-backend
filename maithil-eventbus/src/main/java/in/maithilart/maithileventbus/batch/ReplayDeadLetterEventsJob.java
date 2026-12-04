package in.maithilart.maithileventbus.batch;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.maithileventbus.entity.CommunicatorDelivery;
import in.maithilart.maithileventbus.repository.CommunicatorDeliveryRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Component("replayDeadLetterEventsJob")
public class ReplayDeadLetterEventsJob implements MaithilBatchJob {

    private final CommunicatorDeliveryRepository deliveryRepository;

    public ReplayDeadLetterEventsJob(CommunicatorDeliveryRepository deliveryRepository) {
        this.deliveryRepository = deliveryRepository;
    }

    @Override
    public String getDescription() {
        return "Replays DEAD_LETTER eventbus deliveries back to PENDING with reset retry count (params: maxItems=50, resetAttempts=true, dryRun=true).";
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int maxItems = Math.max(1, Math.min(BatchParamHelper.getInt(parameters, "maxItems", 50), 500));
        boolean resetAttempts = BatchParamHelper.getBoolean(parameters, "resetAttempts", true);
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", true);

        List<CommunicatorDelivery> deadLetters = deliveryRepository.findByStatus("DEAD_LETTER");
        int eligible = Math.min(deadLetters.size(), maxItems);
        int replayed = 0;

        if (!dryRun) {
            Instant now = Instant.now();
            for (int i = 0; i < eligible; i++) {
                CommunicatorDelivery d = deadLetters.get(i);
                d.setStatus("PENDING");
                d.setNextRetryAt(now);
                d.setErrorMessage(null);
                if (resetAttempts) {
                    d.setAttemptCount(0);
                }
                deliveryRepository.save(d);
                replayed++;
            }
        }

        return BatchJobExecutionResult.ok(
                dryRun
                        ? String.format("Dry-run: %d DEAD_LETTER event deliveries found (%d capped for replay).", deadLetters.size(), eligible)
                        : String.format("Replayed %d DEAD_LETTER event deliveries to PENDING.", replayed),
                dryRun ? eligible : replayed,
                Map.of(
                        "dryRun", dryRun,
                        "totalDeadLetters", deadLetters.size(),
                        "eligibleForReplay", eligible,
                        "replayedCount", replayed
                ));
    }
}
