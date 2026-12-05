package in.maithilart.cart.batch;

import in.maithilart.cart.client.ProductClient;
import in.maithilart.cart.client.dto.ProductResponse;
import in.maithilart.cart.client.dto.ProductVariantResponse;
import in.maithilart.cart.entity.Cart;
import in.maithilart.cart.entity.CartItem;
import in.maithilart.cart.repository.CartItemRepository;
import in.maithilart.cart.repository.CartRepository;
import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.common.constants.MaithilConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Component("syncCartWithInactiveProductsJob")
public class SyncCartWithInactiveProductsJob implements MaithilBatchJob {

    private static final Logger log = LoggerFactory.getLogger(SyncCartWithInactiveProductsJob.class);

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final ProductClient productClient;

    public SyncCartWithInactiveProductsJob(CartRepository cartRepository,
                                           CartItemRepository cartItemRepository,
                                           ProductClient productClient) {
        this.cartRepository = cartRepository;
        this.cartItemRepository = cartItemRepository;
        this.productClient = productClient;
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", false);

        Set<UUID> openCartIds = cartRepository.findAll().stream()
                .filter(c -> MaithilConstants.CART_STATUS_ACTIVE.equalsIgnoreCase(c.getStatus())
                        || MaithilConstants.CART_STATUS_ABANDONED.equalsIgnoreCase(c.getStatus()))
                .map(Cart::getCartId)
                .collect(Collectors.toSet());

        if (openCartIds.isEmpty()) {
            return BatchJobExecutionResult.ok("No active or abandoned carts to sync", 0);
        }

        List<CartItem> activeItems = cartItemRepository.findAll().stream()
                .filter(item -> openCartIds.contains(item.getCartId()))
                .toList();

        if (activeItems.isEmpty()) {
            return BatchJobExecutionResult.ok("No items in active or abandoned carts", 0);
        }

        List<UUID> productIds = activeItems.stream().map(CartItem::getProductId).distinct().toList();
        List<ProductResponse> activeProducts;
        try {
            activeProducts = productClient.getProducts(productIds);
        } catch (Exception ex) {
            log.warn("Aborting cart product sync because product-service call failed: {}", ex.getMessage());
            return BatchJobExecutionResult.ok(
                    "Skipped cart product sync because product-service lookup failed cleanly",
                    0,
                    Map.of("activeCartItemsChecked", activeItems.size(), "skippedDueToUpstreamError", true, "dryRun", dryRun)
            );
        }
        if (activeProducts == null) {
            return BatchJobExecutionResult.ok(
                    "Skipped cart product sync because product-service returned null",
                    0,
                    Map.of("activeCartItemsChecked", activeItems.size(), "skippedDueToNullResponse", true, "dryRun", dryRun)
            );
        }

        Map<UUID, Set<UUID>> activeVariantsByProduct = new HashMap<>();
        for (ProductResponse product : activeProducts) {
            if (product != null && product.getId() != null && product.isActive()) {
                Set<UUID> variantIds = product.getVariants() == null ? Set.of()
                        : product.getVariants().stream()
                                .filter(v -> v != null && v.getId() != null && v.isActive())
                                .map(ProductVariantResponse::getId)
                                .collect(Collectors.toSet());
                activeVariantsByProduct.put(product.getId(), variantIds);
            }
        }

        List<CartItem> orphanedItems = activeItems.stream()
                .filter(item -> {
                    Set<UUID> activeVariants = activeVariantsByProduct.get(item.getProductId());
                    if (activeVariants == null) {
                        return true;
                    }
                    return item.getVariantId() != null && !activeVariants.contains(item.getVariantId());
                })
                .toList();

        if (!dryRun && !orphanedItems.isEmpty()) {
            cartItemRepository.deleteAllInBatch(orphanedItems);
        }

        return BatchJobExecutionResult.ok(
                (dryRun ? "[DRY RUN] Found " : "Removed ") + orphanedItems.size() + " cart items for inactive/missing products or variants",
                orphanedItems.size(),
                Map.of("activeCartItemsChecked", activeItems.size(), "orphanedItems", orphanedItems.size(), "dryRun", dryRun)
        );
    }

    @Override
    public String getDescription() {
        return "Safely removes or reports cart items in ACTIVE/ABANDONED carts whose products or variants are inactive/deleted";
    }
}
