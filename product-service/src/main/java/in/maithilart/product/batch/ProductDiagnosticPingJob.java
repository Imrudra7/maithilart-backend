package in.maithilart.product.batch;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.product.repository.CategoryRepository;
import in.maithilart.product.repository.ProductRepository;
import in.maithilart.product.repository.ProductVariantRepository;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;

@Component("productDiagnosticPingJob")
public class ProductDiagnosticPingJob implements MaithilBatchJob {

    private final ProductRepository productRepository;
    private final ProductVariantRepository variantRepository;
    private final CategoryRepository categoryRepository;

    public ProductDiagnosticPingJob(ProductRepository productRepository,
                                    ProductVariantRepository variantRepository,
                                    CategoryRepository categoryRepository) {
        this.productRepository = productRepository;
        this.variantRepository = variantRepository;
        this.categoryRepository = categoryRepository;
    }

    @Override
    public String getDescription() {
        return "Read-only diagnostic ping for product-service verifying DB connectivity and product/variant/category counts.";
    }

    @Override
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        long products = productRepository.count();
        long activeProducts = productRepository.findByIsActiveTrue().size();
        long variants = variantRepository.count();
        long categories = categoryRepository.count();
        String note = BatchParamHelper.getString(parameters, "note", "diagnostic-ok");

        return BatchJobExecutionResult.ok(
                String.format("product-service OK [note=%s]: %d products (%d active), %d variants, %d categories.",
                        note, products, activeProducts, variants, categories),
                products,
                Map.of(
                        "service", "product-service",
                        "timestamp", Instant.now().toString(),
                        "totalProducts", products,
                        "activeProducts", activeProducts,
                        "totalVariants", variants,
                        "totalCategories", categories,
                        "note", note
                ));
    }
}
