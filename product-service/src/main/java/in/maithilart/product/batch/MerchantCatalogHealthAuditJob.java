package in.maithilart.product.batch;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.product.entity.Product;
import in.maithilart.product.entity.ProductVariant;
import in.maithilart.product.repository.CategoryRepository;
import in.maithilart.product.repository.ProductRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component("merchantCatalogHealthAuditJob")
public class MerchantCatalogHealthAuditJob implements MaithilBatchJob {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;

    public MerchantCatalogHealthAuditJob(ProductRepository productRepository,
                                         CategoryRepository categoryRepository) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
    }

    @Override
    public String getDescription() {
        return "Audits catalog quality: products missing image, description, or variants, non-leaf category links, and invalid variant pricing.";
    }

    @Override
    @Transactional(readOnly = true)
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        List<Product> products = productRepository.findAll();

        int missingImage = 0;
        int missingDescription = 0;
        int noVariants = 0;
        int invalidPricing = 0;
        int nonLeafCategory = 0;
        List<UUID> flaggedProductIds = new ArrayList<>();

        for (Product p : products) {
            boolean issue = false;
            if (p.getImageUrl() == null || p.getImageUrl().isBlank()) {
                missingImage++;
                issue = true;
            }
            if (p.getDescription() == null || p.getDescription().isBlank()) {
                missingDescription++;
                issue = true;
            }
            if (p.getVariants() == null || p.getVariants().isEmpty()) {
                noVariants++;
                issue = true;
            } else {
                for (ProductVariant v : p.getVariants()) {
                    if (v.getPrice() == null || v.getPrice().compareTo(BigDecimal.ZERO) <= 0
                            || (v.getSalePrice() != null && v.getSalePrice().compareTo(v.getPrice()) > 0)) {
                        invalidPricing++;
                        issue = true;
                    }
                }
            }
            if (p.getCategoryId() != null && !categoryRepository.isLeafCategory(p.getCategoryId())) {
                nonLeafCategory++;
                issue = true;
            }
            if (issue && flaggedProductIds.size() < 50) {
                flaggedProductIds.add(p.getId());
            }
        }

        Map<String, Object> report = Map.of(
                "totalProducts", products.size(),
                "missingImage", missingImage,
                "missingDescription", missingDescription,
                "noVariants", noVariants,
                "invalidVariantPricing", invalidPricing,
                "nonLeafCategoryProducts", nonLeafCategory,
                "sampleFlaggedProductIds", flaggedProductIds
        );

        return BatchJobExecutionResult.ok(
                String.format("Catalog health audit across %d products: %d flagged (missingImg=%d, noVariants=%d, badPrice=%d).",
                        products.size(), flaggedProductIds.size(), missingImage, noVariants, invalidPricing),
                products.size(),
                report);
    }
}
