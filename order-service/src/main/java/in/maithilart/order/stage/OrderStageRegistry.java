package in.maithilart.order.stage;

import in.maithilart.common.constants.MaithilConstants;

import java.util.*;

/**
 * Single source of truth for MaithilArt order lifecycle stages.
 * Both HaatManager (admin) and MaithilHaat (storefront) consume /order/api/public/stages
 * so adding, renaming, or removing an intermediate stage never causes UI/backend drift.
 */
public final class OrderStageRegistry {

    public record OrderStageDefinition(
            String code,
            String label,
            String journeyLabel,
            int rank,
            boolean journeyVisible,
            boolean terminal,
            boolean failure,
            String headline,
            String copy
    ) {}

    private static final List<OrderStageDefinition> CANONICAL_STAGES = List.of(
            new OrderStageDefinition(
                    MaithilConstants.ORDER_PAYMENT_PENDING,
                    "Payment Pending",
                    "Order Placed",
                    0,
                    true,
                    false,
                    false,
                    "Awaiting payment confirmation",
                    "Your order reservation is ready; complete payment verification to dispatch."
            ),
            new OrderStageDefinition(
                    String.valueOf(MaithilConstants.ORDER_CONFIRMED),
                    "Confirmed",
                    "Verified Pay",
                    1,
                    true,
                    false,
                    false,
                    "Order & payment confirmed",
                    "Your order is confirmed and queued for protective studio packaging."
            ),
            new OrderStageDefinition(
                    String.valueOf(MaithilConstants.ORDER_PROCESSING),
                    "Processing",
                    "Studio Prep",
                    2,
                    true,
                    false,
                    false,
                    "Preparing at the studio",
                    "Artisans are inspecting and preparing your handcrafted pieces."
            ),
            new OrderStageDefinition(
                    MaithilConstants.ORDER_PACKED,
                    "Packed",
                    "Studio Packed",
                    3,
                    true,
                    false,
                    false,
                    "Being packed at the studio",
                    "Your pieces are wrapped in protective museum-grade packaging for dispatch."
            ),
            new OrderStageDefinition(
                    MaithilConstants.ORDER_SHIPPED,
                    "Shipped",
                    "In Transit",
                    4,
                    true,
                    false,
                    false,
                    "On its way to you",
                    "Your parcel has left the Mithila hub and is traveling with our carrier."
            ),
            new OrderStageDefinition(
                    MaithilConstants.ORDER_OUT_FOR_DELIVERY_EVENT,
                    "Out for Delivery",
                    "Out for Delivery",
                    5,
                    true,
                    false,
                    false,
                    "Arriving today",
                    "Your parcel is out for delivery with the local courier partner."
            ),
            new OrderStageDefinition(
                    MaithilConstants.ORDER_DELIVERED,
                    "Delivered",
                    "Delivered",
                    6,
                    true,
                    true,
                    false,
                    "Delivered to your doorstep",
                    "Your handcrafted Mithila collection has arrived safely."
            ),
            new OrderStageDefinition(
                    MaithilConstants.ORDER_CANCELLED,
                    "Cancelled",
                    "Cancelled",
                    -1,
                    false,
                    true,
                    true,
                    "Order cancelled",
                    "This order was cancelled and any held inventory has been released."
            ),
            new OrderStageDefinition(
                    MaithilConstants.ORDER_PAYMENT_FAILED,
                    "Payment Failed",
                    "Payment Failed",
                    -1,
                    false,
                    true,
                    true,
                    "Order did not complete",
                    "Payment could not be verified. You can retry checkout anytime."
            )
    );

    private static final Map<String, OrderStageDefinition> BY_CODE;
    private static final Map<String, String> LEGACY_ALIASES;

    static {
        Map<String, OrderStageDefinition> byCode = new LinkedHashMap<>();
        for (OrderStageDefinition def : CANONICAL_STAGES) {
            byCode.put(def.code(), def);
        }
        BY_CODE = Collections.unmodifiableMap(byCode);

        Map<String, String> aliases = new HashMap<>();
        aliases.put(MaithilConstants.ORDER_CREATED, MaithilConstants.ORDER_PAYMENT_PENDING);
        aliases.put("PENDING_PAYMENT", MaithilConstants.ORDER_PAYMENT_PENDING);
        aliases.put("PENDING", MaithilConstants.ORDER_PAYMENT_PENDING);
        aliases.put("PAID", String.valueOf(MaithilConstants.ORDER_CONFIRMED));
        aliases.put("CONFIRMED", String.valueOf(MaithilConstants.ORDER_CONFIRMED));
        aliases.put("PROCESSING", String.valueOf(MaithilConstants.ORDER_PROCESSING));
        aliases.put("PACKED", MaithilConstants.ORDER_PACKED);
        aliases.put("SHIPPED", MaithilConstants.ORDER_SHIPPED);
        aliases.put(MaithilConstants.ORDER_STATUS_OUT_FOR_DELIVERY, MaithilConstants.ORDER_OUT_FOR_DELIVERY_EVENT);
        aliases.put("DELIVERED", MaithilConstants.ORDER_DELIVERED);
        aliases.put("CANCELLED", MaithilConstants.ORDER_CANCELLED);
        aliases.put("PAYMENT_FAILED", MaithilConstants.ORDER_PAYMENT_FAILED);
        LEGACY_ALIASES = Collections.unmodifiableMap(aliases);
    }

    private OrderStageRegistry() {}

    public static String normalize(String rawStatus) {
        if (rawStatus == null) return "";
        String upper = rawStatus.trim().toUpperCase(Locale.ROOT);
        return LEGACY_ALIASES.getOrDefault(upper, upper);
    }

    public static boolean isValidStatus(String rawStatus) {
        if (rawStatus == null || rawStatus.isBlank()) return false;
        String upper = rawStatus.trim().toUpperCase(Locale.ROOT);
        return BY_CODE.containsKey(upper) || LEGACY_ALIASES.containsKey(upper);
    }

    public static Integer getRank(String rawStatus) {
        String canonical = normalize(rawStatus);
        OrderStageDefinition def = BY_CODE.get(canonical);
        if (def == null || def.rank() < 0) return null;
        return def.rank();
    }

    public static List<OrderStageDefinition> getAllStages() {
        return CANONICAL_STAGES;
    }

    public static List<OrderStageDefinition> getJourneyStages() {
        return CANONICAL_STAGES.stream().filter(OrderStageDefinition::journeyVisible).toList();
    }

    public static Map<String, Object> toMetadataPayload() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("stages", CANONICAL_STAGES);
        payload.put("journeyStages", getJourneyStages());
        payload.put("aliases", LEGACY_ALIASES);
        return payload;
    }
}
