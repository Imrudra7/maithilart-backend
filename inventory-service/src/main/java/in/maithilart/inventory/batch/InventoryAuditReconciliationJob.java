package in.maithilart.inventory.batch;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.inventory.entity.VariantStock;
import in.maithilart.inventory.repository.VariantStockRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Component("inventoryAuditReconciliationJob")
public class InventoryAuditReconciliationJob implements MaithilBatchJob {

    private final VariantStockRepository stockRepository;

    public InventoryAuditReconciliationJob(VariantStockRepository stockRepository) {
        this.stockRepository = stockRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        List<VariantStock> all = stockRepository.findAll();

        List<String> negativeAnomalies = all.stream()
                .filter(v -> (v.getAvailableQuantity() != null && v.getAvailableQuantity() < 0)
                        || (v.getReservedQuantity() != null && v.getReservedQuantity() < 0))
                .map(v -> v.getVariantId().toString())
                .toList();

        long reservedVariantsCount = all.stream()
                .filter(v -> v.getReservedQuantity() != null && v.getReservedQuantity() > 0)
                .count();

        int totalAvailableUnits = all.stream()
                .mapToInt(v -> v.getAvailableQuantity() != null ? v.getAvailableQuantity() : 0)
                .sum();

        int totalReservedUnits = all.stream()
                .mapToInt(v -> v.getReservedQuantity() != null ? v.getReservedQuantity() : 0)
                .sum();

        return BatchJobExecutionResult.ok(
                "Inventory audit across " + all.size() + " variants: anomalies=" + negativeAnomalies.size()
                        + ", totalReservedUnits=" + totalReservedUnits,
                all.size(),
                Map.of(
                        "totalVariants", all.size(),
                        "totalAvailableUnits", totalAvailableUnits,
                        "totalReservedUnits", totalReservedUnits,
                        "reservedVariantsCount", reservedVariantsCount,
                        "negativeAnomalyVariantIds", negativeAnomalies
                )
        );
    }

    @Override
    public String getDescription() {
        return "Audits VariantStock for negative stock anomalies and summarizes available vs reserved units";
    }
}
