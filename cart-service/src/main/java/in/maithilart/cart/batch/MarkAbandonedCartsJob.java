package in.maithilart.cart.batch;

import in.maithilart.cart.entity.Cart;
import in.maithilart.cart.entity.CartItem;
import in.maithilart.cart.repository.CartItemRepository;
import in.maithilart.cart.repository.CartRepository;
import in.maithilart.cart.util.CartEventBridge;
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

@Component("markAbandonedCartsJob")
public class MarkAbandonedCartsJob implements MaithilBatchJob {

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final CartEventBridge cartEventBridge;

    public MarkAbandonedCartsJob(CartRepository cartRepository,
                                 CartItemRepository cartItemRepository,
                                 CartEventBridge cartEventBridge) {
        this.cartRepository = cartRepository;
        this.cartItemRepository = cartItemRepository;
        this.cartEventBridge = cartEventBridge;
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int inactivityHours = Math.max(1, BatchParamHelper.getIntAny(
                parameters, 24, "inactiveHours", "inactivityHours"));
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", false);
        Instant cutoff = Instant.now().minus(inactivityHours, ChronoUnit.HOURS);

        List<Cart> abandoned = cartRepository.findAll().stream()
                .filter(c -> MaithilConstants.CART_STATUS_ACTIVE.equalsIgnoreCase(c.getStatus()))
                .filter(c -> c.getUpdatedAt() != null && c.getUpdatedAt().isBefore(cutoff))
                .filter(c -> !cartItemRepository.findByCartId(c.getCartId()).isEmpty())
                .toList();

        if (!dryRun) {
            for (Cart cart : abandoned) {
                cart.setStatus(MaithilConstants.CART_STATUS_ABANDONED);
            }
            cartRepository.saveAll(abandoned);
            for (Cart cart : abandoned) {
                List<CartItem> items = cartItemRepository.findByCartId(cart.getCartId());
                int totalQty = items.stream().mapToInt(i -> i.getQuantity() != null ? i.getQuantity() : 0).sum();
                if (totalQty > 0) {
                    cartEventBridge.publishCartAbandoned(cart, totalQty);
                }
            }
        }

        return BatchJobExecutionResult.ok(
                (dryRun ? "[DRY RUN] Found " : "Marked ") + abandoned.size() + " carts as ABANDONED",
                abandoned.size(),
                Map.of("inactiveHours", inactivityHours, "inactivityHours", inactivityHours, "dryRun", dryRun)
        );
    }

    @Override
    public String getDescription() {
        return "Marks inactive ACTIVE carts older than inactivityHours (default 24) as ABANDONED";
    }
}
