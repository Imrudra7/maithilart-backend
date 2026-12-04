package in.maithilart.inventory.batch;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.inventory.entity.StockMovement;
import in.maithilart.inventory.repository.StockMovementRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

@Component("archiveOldStockMovementsJob")
public class ArchiveOldStockMovementsJob implements MaithilBatchJob {

    private final StockMovementRepository movementRepository;

    public ArchiveOldStockMovementsJob(StockMovementRepository movementRepository) {
        this.movementRepository = movementRepository;
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int retentionDays = BatchParamHelper.getInt(parameters, "retentionDays", 180);
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", false);
        Instant cutoff = Instant.now().minus(retentionDays, ChronoUnit.DAYS);

        List<StockMovement> oldMovements = movementRepository.findAll().stream()
                .filter(m -> m.getCreatedAt() != null && m.getCreatedAt().isBefore(cutoff))
                .toList();

        if (!dryRun && !oldMovements.isEmpty()) {
            movementRepository.deleteAllInBatch(oldMovements);
        }

        return BatchJobExecutionResult.ok(
                (dryRun ? "[DRY RUN] Found " : "Purged ") + oldMovements.size() + " stock movements older than " + retentionDays + "d",
                oldMovements.size(),
                Map.of("retentionDays", retentionDays, "dryRun", dryRun)
        );
    }

    @Override
    public String getDescription() {
        return "Purges historical StockMovement audit records older than retentionDays (default 180)";
    }
}
