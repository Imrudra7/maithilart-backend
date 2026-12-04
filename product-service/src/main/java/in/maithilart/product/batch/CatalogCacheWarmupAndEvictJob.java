package in.maithilart.product.batch;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.product.cache.CategoryCacheManager;
import in.maithilart.product.cache.ProductCacheManager;
import in.maithilart.product.dto.ProductResponse;
import in.maithilart.product.dto.ProductVariantResponse;
import in.maithilart.product.entity.Product;
import in.maithilart.product.entity.ProductVariant;
import in.maithilart.product.repository.CategoryRepository;
import in.maithilart.product.repository.ProductRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Component("catalogCacheWarmupAndEvictJob")
public class CatalogCacheWarmupAndEvictJob implements MaithilBatchJob {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final ProductCacheManager productCacheManager;
    private final CategoryCacheManager categoryCacheManager;

    public CatalogCacheWarmupAndEvictJob(ProductRepository productRepository,
                                         CategoryRepository categoryRepository,
                                         ProductCacheManager productCacheManager,
                                         CategoryCacheManager categoryCacheManager) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.productCacheManager = productCacheManager;
        this.categoryCacheManager = categoryCacheManager;
    }

    @Override
    public String getDescription() {
        return "Refreshes Redis product & category caches across active catalog (params: evictCategories=true, warmProducts=true, limit=200).";
    }

    @Override
    @Transactional(readOnly = true)
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        boolean evictCategories = BatchParamHelper.getBoolean(parameters, "evictCategories", true);
        boolean warmProducts = BatchParamHelper.getBoolean(parameters, "warmProducts", true);
        int limit = Math.max(10, Math.min(BatchParamHelper.getInt(parameters, "limit", 200), 2000));

        int evictedMerchants = 0;
        if (evictCategories) {
            categoryCacheManager.evictAll(null);
            Set<UUID> merchantIds = new HashSet<>();
            categoryRepository.findAll().forEach(cat -> {
                if (cat.getMerchantId() != null) {
                    merchantIds.add(cat.getMerchantId());
                }
            });
            for (UUID merchantId : merchantIds) {
                categoryCacheManager.evictAll(merchantId);
                evictedMerchants++;
            }
        }

        int warmedCount = 0;
        if (warmProducts) {
            List<Product> activeProducts = productRepository.findByIsActiveTrue();
            for (Product product : activeProducts) {
                if (warmedCount >= limit) {
                    break;
                }
                productCacheManager.put(toProductResponse(product));
                warmedCount++;
            }
        }

        Map<String, Object> summary = Map.of(
                "evictCategories", evictCategories,
                "evictedMerchantCaches", evictedMerchants,
                "warmProducts", warmProducts,
                "warmedProductCount", warmedCount
        );
        return BatchJobExecutionResult.ok(
                String.format("Catalog cache refresh completed: %d products warmed, %d merchant category caches evicted.",
                        warmedCount, evictedMerchants),
                warmedCount + evictedMerchants,
                summary);
    }

    private ProductResponse toProductResponse(Product p) {
        ProductResponse dto = new ProductResponse();
        dto.setId(p.getId());
        dto.setName(p.getName());
        dto.setSlug(p.getSlug());
        dto.setDescription(p.getDescription());
        dto.setCategoryId(p.getCategoryId());
        dto.setMerchantId(p.getMerchantId());
        dto.setType(p.getType());
        dto.setAttributes(p.getAttributes());
        dto.setImageUrl(p.getImageUrl());
        dto.setActive(p.isActive());
        dto.setCreatedAt(p.getCreatedAt());
        dto.setUpdatedAt(p.getUpdatedAt());
        if (p.getVariants() != null) {
            List<ProductVariantResponse> variants = new ArrayList<>();
            for (ProductVariant v : p.getVariants()) {
                ProductVariantResponse vr = new ProductVariantResponse();
                vr.setId(v.getId());
                vr.setSkuCode(v.getSkuCode());
                vr.setPrice(v.getPrice());
                vr.setSalePrice(v.getSalePrice());
                vr.setVariantAttributes(v.getVariantAttributes());
                vr.setActive(v.isActive());
                variants.add(vr);
            }
            dto.setVariants(variants);
        }
        return dto;
    }
}
