package in.maithilart.cart.batch;

import in.maithilart.cart.client.ProductClient;
import in.maithilart.cart.client.dto.ProductResponse;
import in.maithilart.cart.entity.Cart;
import in.maithilart.cart.entity.CartItem;
import in.maithilart.cart.repository.CartItemRepository;
import in.maithilart.cart.repository.CartRepository;
import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.common.constants.MaithilConstants;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Component("syncCartWithInactiveProductsJob")
public class SyncCartWithInactiveProductsJob implements MaithilBatchJob {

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

        Set<UUID> activeCartIds = cartRepository.findAll().stream()
                .filter(c -> MaithilConstants.CART_STATUS_ACTIVE.equalsIgnoreCase(c.getStatus()))
                .map(Cart::getCartId)
                .collect(Collectors.toSet());

        if (activeCartIds.isEmpty()) {
            return BatchJobExecutionResult.ok("No active carts to sync", 0);
        }

        List<CartItem> activeItems = cartItemRepository.findAll().stream()
                .filter(item -> activeCartIds.contains(item.getCartId()))
                .toList();

        if (activeItems.isEmpty()) {
            return BatchJobExecutionResult.ok("No items in active carts", 0);
        }

        List<UUID> productIds = activeItems.stream().map(CartItem::getProductId).distinct().toList();
        List<ProductResponse> activeProducts = productClient.getProducts(productIds);
        Set<UUID> activeProductIds = activeProducts.stream()
                .map(ProductResponse::getId)
                .collect(Collectors.toSet());

        List<CartItem> orphanedItems = activeItems.stream()
                .filter(item -> !activeProductIds.contains(item.getProductId()))
                .toList();

        if (!dryRun && !orphanedItems.isEmpty()) {
            cartItemRepository.deleteAllInBatch(orphanedItems);
        }

        return BatchJobExecutionResult.ok(
                (dryRun ? "[DRY RUN] Found " : "Removed ") + orphanedItems.size() + " cart items for inactive/missing products",
                orphanedItems.size(),
                Map.of("activeCartItemsChecked", activeItems.size(), "orphanedItems", orphanedItems.size(), "dryRun", dryRun)
        );
    }

    @Override
    public String getDescription() {
        return "Removes or reports cart items in ACTIVE carts whose products are inactive or deleted";
    }
}
