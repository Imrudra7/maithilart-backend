package in.maithilart.cart.batch;

import in.maithilart.cart.entity.Cart;
import in.maithilart.cart.repository.CartItemRepository;
import in.maithilart.cart.repository.CartRepository;
import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.common.constants.MaithilConstants;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component("expireAndPurgeOldCartsJob")
public class ExpireAndPurgeOldCartsJob implements MaithilBatchJob {

    private static final Set<String> PURGEABLE_STATUSES = Set.of(
            MaithilConstants.CART_STATUS_ABANDONED,
            MaithilConstants.CART_STATUS_CHECKED_OUT,
            MaithilConstants.CART_STATUS_EXPIRED
    );

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;

    public ExpireAndPurgeOldCartsJob(CartRepository cartRepository, CartItemRepository cartItemRepository) {
        this.cartRepository = cartRepository;
        this.cartItemRepository = cartItemRepository;
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int retentionDays = BatchParamHelper.getInt(parameters, "retentionDays", 30);
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", false);
        Instant cutoff = Instant.now().minus(retentionDays, ChronoUnit.DAYS);

        List<Cart> oldCarts = cartRepository.findAll().stream()
                .filter(c -> c.getStatus() != null && PURGEABLE_STATUSES.contains(c.getStatus().toUpperCase()))
                .filter(c -> c.getUpdatedAt() != null && c.getUpdatedAt().isBefore(cutoff))
                .toList();

        if (!dryRun && !oldCarts.isEmpty()) {
            for (Cart cart : oldCarts) {
                cartItemRepository.deleteByCartId(cart.getCartId());
            }
            cartRepository.deleteAllInBatch(oldCarts);
        }

        return BatchJobExecutionResult.ok(
                (dryRun ? "[DRY RUN] Found " : "Purged ") + oldCarts.size() + " old carts older than " + retentionDays + "d",
                oldCarts.size(),
                Map.of("retentionDays", retentionDays, "dryRun", dryRun)
        );
    }

    @Override
    public String getDescription() {
        return "Deletes old ABANDONED, CHECKED_OUT, and EXPIRED carts and items older than retentionDays (default 30)";
    }
}
