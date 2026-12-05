package in.maithilart.product.batch;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.product.cache.ProductCacheManager;
import in.maithilart.product.client.InventoryClient;
import in.maithilart.product.client.dto.InventoryResponse;
import in.maithilart.product.dto.ProductResponse;
import in.maithilart.product.entity.Product;
import in.maithilart.product.entity.ProductVariant;
import in.maithilart.product.repository.ProductRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component("deactivateZeroStockProductsJob")
public class DeactivateZeroStockProductsJob implements MaithilBatchJob {

    private static final Logger log = LoggerFactory.getLogger(DeactivateZeroStockProductsJob.class);

    private final ProductRepository productRepository;
    private final InventoryClient inventoryClient;
    private final ProductCacheManager productCacheManager;

    public DeactivateZeroStockProductsJob(ProductRepository productRepository,
                                          InventoryClient inventoryClient,
                                          ProductCacheManager productCacheManager) {
        this.productRepository = productRepository;
        this.inventoryClient = inventoryClient;
        this.productCacheManager = productCacheManager;
    }

    @Override
    public String getDescription() {
        return "Checks active products against inventory-service bulk stock; flags/deactivates products with zero available stock across all variants (params: dryRun=true, batchSize=100).";
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", true);
        int batchSize = Math.max(10, Math.min(BatchParamHelper.getInt(parameters, "batchSize", 100), 500));

        List<Product> activeProducts = productRepository.findByIsActiveTrue();
        List<UUID> allVariantIds = new ArrayList<>();
        for (Product product : activeProducts) {
            if (product.getVariants() != null) {
                for (ProductVariant variant : product.getVariants()) {
                    if (variant.getId() != null) {
                        allVariantIds.add(variant.getId());
                    }
                }
            }
        }

        if (allVariantIds.isEmpty()) {
            return BatchJobExecutionResult.ok("No active product variants found to inspect.", 0);
        }

        Map<UUID, Integer> availableByVariant = new HashMap<>();
        int failedBatches = 0;
        for (int i = 0; i < allVariantIds.size(); i += batchSize) {
            List<UUID> chunk = allVariantIds.subList(i, Math.min(i + batchSize, allVariantIds.size()));
            try {
                MaithilResponse<List<InventoryResponse>> resp = inventoryClient.getBulkStocks(chunk);
                if (resp != null && resp.getData() != null) {
                    for (InventoryResponse inv : resp.getData()) {
                        if (inv.getVariantId() != null) {
                            int avail = inv.getAvailableQuantity() != null ? inv.getAvailableQuantity() : 0;
                            int reserved = inv.getReservedQuantity() != null ? inv.getReservedQuantity() : 0;
                            availableByVariant.put(inv.getVariantId(), Math.max(0, avail) + Math.max(0, reserved));
                        }
                    }
                }
            } catch (Exception ex) {
                failedBatches++;
                log.warn("Inventory bulk stock fetch failed for chunk size {}: {}", chunk.size(), ex.getMessage());
            }
        }

        int zeroStockProducts = 0;
        int deactivated = 0;
        List<UUID> affectedIds = new ArrayList<>();

        for (Product product : activeProducts) {
            List<ProductVariant> variants = product.getVariants();
            if (variants == null || variants.isEmpty()) {
                continue;
            }
            boolean anyStockKnown = false;
            boolean anyInStock = false;
            for (ProductVariant v : variants) {
                Integer qty = availableByVariant.get(v.getId());
                if (qty != null) {
                    anyStockKnown = true;
                    if (qty > 0) {
                        anyInStock = true;
                        break;
                    }
                }
            }
            if (anyStockKnown && !anyInStock) {
                zeroStockProducts++;
                affectedIds.add(product.getId());
                if (!dryRun) {
                    product.setActive(false);
                    productRepository.save(product);
                    ProductResponse evictTarget = new ProductResponse();
                    evictTarget.setId(product.getId());
                    evictTarget.setSlug(product.getSlug());
                    productCacheManager.evict(evictTarget);
                    deactivated++;
                }
            }
        }

        Map<String, Object> details = Map.of(
                "dryRun", dryRun,
                "activeProductsChecked", activeProducts.size(),
                "variantsQueried", allVariantIds.size(),
                "failedInventoryBatches", failedBatches,
                "zeroStockProducts", zeroStockProducts,
                "deactivatedProducts", deactivated,
                "affectedProductIds", affectedIds
        );

        String msg = dryRun
                ? String.format("Dry-run: found %d zero-stock active products out of %d checked.", zeroStockProducts, activeProducts.size())
                : String.format("Deactivated %d zero-stock products out of %d checked.", deactivated, activeProducts.size());
        return BatchJobExecutionResult.ok(msg, dryRun ? zeroStockProducts : deactivated, details);
    }
}
