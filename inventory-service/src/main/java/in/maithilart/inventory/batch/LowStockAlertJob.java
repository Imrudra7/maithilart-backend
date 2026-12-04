package in.maithilart.inventory.batch;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.inventory.entity.VariantStock;
import in.maithilart.inventory.repository.VariantStockRepository;
import in.maithilart.inventory.util.InventoryEventBridge;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Component("lowStockAlertJob")
public class LowStockAlertJob implements MaithilBatchJob {

    private final VariantStockRepository stockRepository;
    private final InventoryEventBridge inventoryEventBridge;

    public LowStockAlertJob(VariantStockRepository stockRepository, InventoryEventBridge inventoryEventBridge) {
        this.stockRepository = stockRepository;
        this.inventoryEventBridge = inventoryEventBridge;
    }

    @Override
    @Transactional(readOnly = true)
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int threshold = BatchParamHelper.getInt(parameters, "threshold", 5);
        boolean notify = BatchParamHelper.getBoolean(parameters, "notify", true);

        List<VariantStock> lowStocks = stockRepository.findAll().stream()
                .filter(v -> v.getAvailableQuantity() != null && v.getAvailableQuantity() <= threshold)
                .toList();

        long outOfStockCount = lowStocks.stream()
                .filter(v -> v.getAvailableQuantity() <= 0)
                .count();

        List<Map<String, Object>> alerts = lowStocks.stream()
                .limit(50)
                .map(v -> Map.<String, Object>of(
                        "variantId", v.getVariantId().toString(),
                        "productId", v.getProductId().toString(),
                        "availableQuantity", v.getAvailableQuantity(),
                        "reservedQuantity", v.getReservedQuantity(),
                        "warehouseCode", v.getWarehouseCode() != null ? v.getWarehouseCode() : "DEFAULT"
                ))
                .toList();

        if (notify && !lowStocks.isEmpty()) {
            inventoryEventBridge.publishBatchLowStockSummary(threshold, lowStocks.size(), outOfStockCount, alerts);
        }

        return BatchJobExecutionResult.ok(
                "Low stock audit: " + lowStocks.size() + " variants <= " + threshold + " (" + outOfStockCount + " out of stock)",
                lowStocks.size(),
                Map.of("threshold", threshold, "lowStockCount", lowStocks.size(), "outOfStockCount", outOfStockCount, "variants", alerts)
        );
    }

    @Override
    public String getDescription() {
        return "Scans variants with availableQuantity <= threshold (default 5) and reports low/zero stock alerts";
    }
}
