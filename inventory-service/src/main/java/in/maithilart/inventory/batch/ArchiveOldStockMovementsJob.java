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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component("archiveOldStockMovementsJob")
public class ArchiveOldStockMovementsJob implements MaithilBatchJob {

    private final StockMovementRepository movementRepository;

    public ArchiveOldStockMovementsJob(StockMovementRepository movementRepository) {
        this.movementRepository = movementRepository;
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int retentionDays = Math.max(7, BatchParamHelper.getInt(parameters, "retentionDays", 180));
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", false);
        Instant cutoff = Instant.now().minus(retentionDays, ChronoUnit.DAYS);

        List<StockMovement> allMovements = movementRepository.findAll();
        Set<String> settledKeys = new HashSet<>();
        for (StockMovement m : allMovements) {
            if (m.getOrderId() != null && m.getVariantId() != null
                    && ("PAYMENT_CONFIRMED_DEDUCTION".equals(m.getMovementType())
                            || "ORDER_RELEASED".equals(m.getMovementType()))) {
                settledKeys.add(m.getOrderId() + ":" + m.getVariantId());
            }
        }

        List<StockMovement> oldMovements = allMovements.stream()
                .filter(m -> m.getCreatedAt() != null && m.getCreatedAt().isBefore(cutoff))
                .filter(m -> !("ORDER_RESERVED".equals(m.getMovementType())
                        && m.getOrderId() != null
                        && m.getVariantId() != null
                        && !settledKeys.contains(m.getOrderId() + ":" + m.getVariantId())))
                .toList();

        if (!dryRun && !oldMovements.isEmpty()) {
            movementRepository.deleteAllInBatch(oldMovements);
        }

        return BatchJobExecutionResult.ok(
                (dryRun ? "[DRY RUN] Found " : "Purged ") + oldMovements.size() + " settled stock movements older than " + retentionDays + "d",
                oldMovements.size(),
                Map.of("retentionDays", retentionDays, "dryRun", dryRun)
        );
    }

    @Override
    public String getDescription() {
        return "Purges settled historical StockMovement records older than retentionDays (min 7, default 180) while preserving unsettled ORDER_RESERVED rows";
    }
}
