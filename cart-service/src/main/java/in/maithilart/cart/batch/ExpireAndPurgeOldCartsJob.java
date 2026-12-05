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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component("expireAndPurgeOldCartsJob")
public class ExpireAndPurgeOldCartsJob implements MaithilBatchJob {

    private static final Set<String> PURGEABLE_STATUSES = Set.of(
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
        int expireDays = Math.max(1, BatchParamHelper.getInt(parameters, "expireDays", 30));
        int purgeDays = Math.max(expireDays, BatchParamHelper.getIntAny(
                parameters, 90, "purgeDays", "retentionDays"));
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", false);
        Instant expireCutoff = Instant.now().minus(expireDays, ChronoUnit.DAYS);
        Instant purgeCutoff = Instant.now().minus(purgeDays, ChronoUnit.DAYS);

        List<Cart> allCarts = cartRepository.findAll();
        List<Cart> toExpire = allCarts.stream()
                .filter(c -> MaithilConstants.CART_STATUS_ABANDONED.equalsIgnoreCase(c.getStatus()))
                .filter(c -> c.getUpdatedAt() != null && c.getUpdatedAt().isBefore(expireCutoff))
                .toList();

        List<Cart> toPurge = allCarts.stream()
                .filter(c -> c.getStatus() != null && PURGEABLE_STATUSES.contains(c.getStatus().toUpperCase()))
                .filter(c -> c.getUpdatedAt() != null && c.getUpdatedAt().isBefore(purgeCutoff))
                .toList();

        if (!dryRun) {
            if (!toExpire.isEmpty()) {
                List<Cart> expiredUpdates = new ArrayList<>(toExpire.size());
                for (Cart c : toExpire) {
                    c.setStatus(MaithilConstants.CART_STATUS_EXPIRED);
                    expiredUpdates.add(c);
                }
                cartRepository.saveAll(expiredUpdates);
            }
            if (!toPurge.isEmpty()) {
                for (Cart cart : toPurge) {
                    cartItemRepository.deleteByCartId(cart.getCartId());
                }
                cartRepository.deleteAllInBatch(toPurge);
            }
        }

        int affected = toExpire.size() + toPurge.size();
        return BatchJobExecutionResult.ok(
                (dryRun ? "[DRY RUN] " : "") + "Expired " + toExpire.size()
                        + " abandoned carts (>" + expireDays + "d), purged "
                        + toPurge.size() + " old carts (>" + purgeDays + "d)",
                affected,
                Map.of("expireDays", expireDays, "purgeDays", purgeDays,
                        "expiredCount", toExpire.size(), "purgedCount", toPurge.size(), "dryRun", dryRun)
        );
    }

    @Override
    public String getDescription() {
        return "Transitions ABANDONED carts older than expireDays to EXPIRED and purges EXPIRED/CHECKED_OUT carts older than purgeDays";
    }
}
