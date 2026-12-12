package in.maithilart.notification.service;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.dto.DeliveryRecord;
import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.common.event.util.Messenger;
import in.maithilart.notification.client.OrderClient;
import in.maithilart.notification.client.UserClient;
import in.maithilart.notification.client.dto.OrderAddressResponse;
import in.maithilart.notification.client.dto.OrderItemResponse;
import in.maithilart.notification.client.dto.OrderResponse;
import in.maithilart.notification.client.dto.UserProfileResponse;
import in.maithilart.notification.entity.NotificationSubscriptionPreference;

/**
 * Unpacks communicator event payloads & metadata and enriches missing recipient
 * or order snapshot attributes via internal Feign calls so every Email,
 * WhatsApp, SMS, and Push template renders complete, accurate business data
 * (including asynchronous webhook events where JWT principal metadata is absent).
 */
@Service
public class NotificationPayloadEnricher {

    private static final Logger log = LoggerFactory.getLogger(NotificationPayloadEnricher.class);
    private static final DateTimeFormatter IST_DATE =
            DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a").withZone(ZoneId.of("Asia/Kolkata"));
    private static final Set<String> ADMIN_OPS_EVENTS = Set.of(
            MaithilConstants.PRODUCT_CREATED,
            MaithilConstants.PRODUCT_UPDATED,
            MaithilConstants.PRODUCT_DELETED,
            MaithilConstants.INVENTORY_LOW_STOCK_EVENT,
            MaithilConstants.PRODUCT_REVIEW_SUBMITTED);

    private final Messenger messenger;
    private final OrderClient orderClient;
    private final UserClient userClient;
    private final TemplateRenderEngine renderEngine;
    private final NotificationSubscriptionService subscriptionService;
    private final String frontendUrl;
    private final String adminEmail;
    private final String adminPhone;
    private final Executor internalIoExecutor;

    public NotificationPayloadEnricher(
            Messenger messenger,
            OrderClient orderClient,
            UserClient userClient,
            TemplateRenderEngine renderEngine,
            NotificationSubscriptionService subscriptionService,
            @Value("${maithil.frontend.url:https://maithilhaat.in}") String frontendUrl,
            @Value("${maithil.notification.admin-email:notifications@maithilart.in}") String adminEmail,
            @Value("${maithil.notification.admin-phone:}") String adminPhone) {
        this(messenger, orderClient, userClient, renderEngine, subscriptionService,
                frontendUrl, adminEmail, adminPhone, Runnable::run);
    }

    @Autowired
    public NotificationPayloadEnricher(
            Messenger messenger,
            OrderClient orderClient,
            UserClient userClient,
            TemplateRenderEngine renderEngine,
            NotificationSubscriptionService subscriptionService,
            @Value("${maithil.frontend.url:https://maithilhaat.in}") String frontendUrl,
            @Value("${maithil.notification.admin-email:notifications@maithilart.in}") String adminEmail,
            @Value("${maithil.notification.admin-phone:}") String adminPhone,
            @Qualifier("maithilInternalIoExecutor") Executor internalIoExecutor) {
        this.messenger = messenger;
        this.orderClient = orderClient;
        this.userClient = userClient;
        this.renderEngine = renderEngine;
        this.subscriptionService = subscriptionService;
        this.frontendUrl = frontendUrl.endsWith("/")
                ? frontendUrl.substring(0, frontendUrl.length() - 1)
                : frontendUrl;
        this.adminEmail = adminEmail != null ? adminEmail.trim() : "";
        this.adminPhone = adminPhone != null ? adminPhone.trim() : "";
        this.internalIoExecutor = internalIoExecutor != null ? internalIoExecutor : Runnable::run;
    }

    public Map<String, Object> enrich(DeliveryRecord delivery) {
        Map<String, Object> ctx = new HashMap<>();

        if (delivery.getPayload() != null && !delivery.getPayload().isBlank()) {
            Map<String, Object> unpacked = messenger.unpack(delivery.getPayload());
            if (unpacked != null) {
                ctx.putAll(unpacked);
            }
        }
        if (delivery.getMetadata() != null && !delivery.getMetadata().isBlank()) {
            Map<String, Object> meta = messenger.unpack(delivery.getMetadata());
            if (meta != null) {
                ctx.putAll(meta);
            }
        }

        ctx.putIfAbsent("eventType", delivery.getEventType());
        ctx.putIfAbsent("eventId", delivery.getEventId() != null ? delivery.getEventId().toString() : "");
        ctx.put("frontendUrl", frontendUrl);
        ctx.put("shopUrl", frontendUrl + "/shop");
        ctx.put("supportEmail", "support@maithilart.in");

        String resetToken = firstString(ctx, List.of("resetToken"));
        if (resetToken != null && !resetToken.isBlank()) {
            ctx.put("resetUrl", frontendUrl + "/reset-password?token="
                    + java.net.URLEncoder.encode(resetToken, java.nio.charset.StandardCharsets.UTF_8));
            ctx.putIfAbsent("expiresInMinutes", 30);
        }

        String orderIdStr = firstString(ctx, List.of("orderId"));
        if (orderIdStr == null && "ORDER".equalsIgnoreCase(delivery.getEntityType()) && delivery.getEntityId() != null) {
            orderIdStr = delivery.getEntityId().toString();
            ctx.put("orderId", orderIdStr);
        }

        String userIdStr = firstString(ctx, List.of("userId"));
        if (userIdStr == null && "USER".equalsIgnoreCase(delivery.getEntityType()) && delivery.getEntityId() != null) {
            userIdStr = delivery.getEntityId().toString();
            ctx.put("userId", userIdStr);
        }

        boolean needsEmail = renderEngine.resolveRecipientEmail(ctx) == null;
        boolean needsPhone = renderEngine.resolveRecipientPhone(ctx) == null;
        boolean needsName = firstString(ctx, List.of("fullName", "customerName")) == null;
        boolean fetchOrder = orderIdStr != null;
        boolean fetchUser = userIdStr != null && (needsEmail || needsPhone || needsName);

        if (fetchOrder && fetchUser) {
            final String oid = orderIdStr;
            final String uid = userIdStr;
            CompletableFuture<OrderResponse> orderFuture = CompletableFuture
                    .supplyAsync(() -> fetchOrderSafely(oid), internalIoExecutor)
                    .orTimeout(5000L, TimeUnit.MILLISECONDS)
                    .exceptionally(ex -> null);
            CompletableFuture<UserProfileResponse> userFuture = CompletableFuture
                    .supplyAsync(() -> fetchUserSafely(uid), internalIoExecutor)
                    .orTimeout(5000L, TimeUnit.MILLISECONDS)
                    .exceptionally(ex -> null);
            CompletableFuture.allOf(orderFuture, userFuture).join();
            applyOrderToContext(ctx, orderFuture.join());
            applyUserToContext(ctx, userFuture.join());
        } else {
            if (fetchOrder) {
                applyOrderToContext(ctx, fetchOrderSafely(orderIdStr));
            }
            boolean stillNeedsUser = renderEngine.resolveRecipientEmail(ctx) == null
                    || renderEngine.resolveRecipientPhone(ctx) == null
                    || firstString(ctx, List.of("fullName", "customerName")) == null;
            if (userIdStr != null && stillNeedsUser) {
                applyUserToContext(ctx, fetchUserSafely(userIdStr));
            }
        }

        if (ADMIN_OPS_EVENTS.contains(delivery.getEventType())) {
            enrichAdminOpsRecipient(ctx, delivery);
        }

        enrichFromSubscriptionPreferences(ctx);
        normalizeDerivedFields(ctx);
        return ctx;
    }

    private void enrichAdminOpsRecipient(Map<String, Object> ctx, DeliveryRecord delivery) {
        if (!adminEmail.isBlank()) {
            ctx.put("email", adminEmail);
            ctx.put("recipientEmail", adminEmail);
        }
        if (renderEngine.resolveRecipientPhone(ctx) == null && !adminPhone.isBlank()) {
            ctx.put("phoneNumber", adminPhone);
        }
        ctx.putIfAbsent("fullName", "MaithilHaat Studio Ops");
        ctx.putIfAbsent("customerName", "MaithilHaat Studio Ops");
        ctx.putIfAbsent("deviceToken", "ADMIN_OPS");
        if (delivery.getEntityId() != null) {
            ctx.putIfAbsent("productId", delivery.getEntityId().toString());
        }
        if (ctx.get("variants") instanceof List<?> variants) {
            ctx.putIfAbsent("variantsCount", variants.size());
        }
        ctx.putIfAbsent("variantsCount", 1);
        ctx.putIfAbsent("lowStockCount", 1);
        ctx.putIfAbsent("outOfStockCount", Boolean.TRUE.equals(ctx.get("outOfStock")) ? 1 : 0);
        ctx.putIfAbsent("warehouseCode", "DEFAULT");
    }

    private void enrichFromSubscriptionPreferences(Map<String, Object> ctx) {
        try {
            NotificationSubscriptionPreference pref = subscriptionService.findForPayload(ctx).orElse(null);
            if (pref == null) {
                return;
            }
            if (renderEngine.resolveRecipientEmail(ctx) == null && pref.getEmail() != null && !pref.getEmail().isBlank()) {
                ctx.put("email", pref.getEmail());
            }
            if (renderEngine.resolveRecipientPhone(ctx) == null
                    && pref.getPhoneNumber() != null && !pref.getPhoneNumber().isBlank()) {
                ctx.put("phoneNumber", pref.getPhoneNumber());
            }
            if (pref.getDeviceToken() != null && !pref.getDeviceToken().isBlank()) {
                ctx.putIfAbsent("deviceToken", pref.getDeviceToken());
            }
            if (pref.getUnsubscribeToken() != null && !pref.getUnsubscribeToken().isBlank()) {
                ctx.put("unsubscribeToken", pref.getUnsubscribeToken());
                ctx.put("unsubscribeUrl", frontendUrl + "/unsubscribe?token=" + pref.getUnsubscribeToken());
            }
        } catch (Exception ex) {
            log.debug("Optional preference enrichment skipped: {}", ex.getMessage());
        }
    }

    private OrderResponse fetchOrderSafely(String orderIdStr) {
        try {
            UUID orderId = UUID.fromString(orderIdStr);
            MaithilResponse<OrderResponse> res = orderClient.getOrder(orderId);
            return res != null ? res.getData() : null;
        } catch (Exception ex) {
            log.debug("Optional order enrichment skipped for orderId={}: {}", orderIdStr, ex.getMessage());
            return null;
        }
    }

    private void applyOrderToContext(Map<String, Object> ctx, OrderResponse order) {
        if (order == null) {
            return;
        }
        try {

            ctx.putIfAbsent("orderStatus", order.getStatus());
            ctx.put("status", order.getStatus());
            if (order.getToPay() != null) {
                ctx.putIfAbsent("toPay", formatMoney(order.getToPay()));
                ctx.putIfAbsent("amount", formatMoney(order.getToPay()));
            }
            if (order.getItemTotalAmount() != null) {
                ctx.putIfAbsent("subtotal", formatMoney(order.getItemTotalAmount()));
            }
            BigDecimal subtotal = order.getItemTotalAmount() != null ? order.getItemTotalAmount() : BigDecimal.ZERO;
            BigDecimal discounted = order.getDiscountedItemTotalAmount() != null ? order.getDiscountedItemTotalAmount() : subtotal;
            BigDecimal savings = subtotal.subtract(discounted).max(BigDecimal.ZERO);
            ctx.putIfAbsent("savings", formatMoney(savings));
            ctx.putIfAbsent("handlingFee", formatMoney(order.getHandlingFee()));
            ctx.putIfAbsent("deliveryFee", formatMoney(order.getDeliveryPartnerFee()));
            ctx.putIfAbsent("platformFee", formatMoney(order.getPlatformFee()));

            if (order.getCreatedAt() != null) {
                ctx.putIfAbsent("orderDate", IST_DATE.format(order.getCreatedAt()));
            }

            OrderAddressResponse addr = order.getAddress();
            if (addr != null) {
                ctx.putIfAbsent("fullName", addr.getFullName());
                ctx.putIfAbsent("customerName", addr.getFullName());
                ctx.putIfAbsent("phoneNumber", addr.getPhoneNumber());
                ctx.putIfAbsent("city", addr.getCity());
                ctx.putIfAbsent("state", addr.getState());
                ctx.putIfAbsent("postalCode", addr.getPostalCode());
                ctx.putIfAbsent("shippingAddress", formatAddress(addr));
            }

            List<OrderItemResponse> items = order.getItems();
            if (items != null && !items.isEmpty()) {
                int count = items.stream().mapToInt(OrderItemResponse::getQuantity).sum();
                ctx.put("itemsCount", count);
                ctx.put("itemsSummary", buildItemsSummary(items));
                ctx.put("itemsHtmlRows", buildItemsHtmlRows(items));
            }
        } catch (Exception ex) {
            log.debug("Optional order enrichment mapping skipped: {}", ex.getMessage());
        }
    }

    private UserProfileResponse fetchUserSafely(String userIdStr) {
        try {
            UUID userId = UUID.fromString(userIdStr);
            MaithilResponse<UserProfileResponse> res = userClient.getUserById(userId);
            return res != null ? res.getData() : null;
        } catch (Exception ex) {
            log.debug("Optional user enrichment skipped for userId={}: {}", userIdStr, ex.getMessage());
            return null;
        }
    }

    private void applyUserToContext(Map<String, Object> ctx, UserProfileResponse user) {
        if (user == null) {
            return;
        }
        if (user.getEmail() != null && !user.getEmail().isBlank()) {
            ctx.putIfAbsent("email", user.getEmail());
        }
        if (user.getFullName() != null && !user.getFullName().isBlank()) {
            ctx.putIfAbsent("fullName", user.getFullName());
            ctx.putIfAbsent("customerName", user.getFullName());
        }
        if (user.getPhoneNumber() != null && !user.getPhoneNumber().isBlank()) {
            ctx.putIfAbsent("phoneNumber", user.getPhoneNumber());
        }
    }

    private void normalizeDerivedFields(Map<String, Object> ctx) {
        String fullName = firstString(ctx, List.of("fullName", "customerName"));
        if (fullName == null && ctx.get("address") instanceof Map<?, ?> addr) {
            fullName = firstStringObj(addr.get("fullName"));
            if (fullName != null) {
                ctx.put("fullName", fullName);
            }
            putIfPresent(ctx, "city", addr.get("city"));
            putIfPresent(ctx, "state", addr.get("state"));
            putIfPresent(ctx, "postalCode", addr.get("postalCode"));
            putIfPresent(ctx, "phoneNumber", addr.get("phoneNumber"));
        }

        if (fullName == null || fullName.isBlank() || "null".equalsIgnoreCase(fullName.trim())) {
            fullName = "Collector";
        }
        ctx.put("fullName", fullName);
        ctx.put("customerName", fullName);
        ctx.put("name", fullName);
        String firstName = fullName.contains(" ") ? fullName.substring(0, fullName.indexOf(' ')) : fullName;
        ctx.put("firstName", firstName);

        String orderId = firstString(ctx, List.of("orderId"));
        if (orderId != null) {
            String compact = orderId.replace("-", "");
            ctx.put("shortOrderId", "#" + (compact.length() >= 8 ? compact.substring(0, 8) : compact).toUpperCase(Locale.ROOT));
            ctx.put("orderUrl", frontendUrl + "/orders/" + orderId);
            ctx.put("trackingUrl", frontendUrl + "/orders/" + orderId);
        } else {
            ctx.putIfAbsent("shortOrderId", "#MH-ORDER");
            ctx.putIfAbsent("orderUrl", frontendUrl + "/orders");
            ctx.putIfAbsent("trackingUrl", frontendUrl + "/orders");
        }

        if (ctx.get("amount") != null) {
            ctx.put("amount", formatMoneyObject(ctx.get("amount")));
        }
        if (ctx.get("toPay") != null) {
            ctx.put("toPay", formatMoneyObject(ctx.get("toPay")));
            ctx.putIfAbsent("amount", ctx.get("toPay"));
        }

        Object rawStatus = ctx.getOrDefault("status", ctx.get("orderStatus"));
        if (rawStatus != null) {
            String status = String.valueOf(rawStatus).trim();
            ctx.put("orderStatus", status);
            ctx.put("statusLabel", prettifyStatus(status));
        } else {
            ctx.putIfAbsent("orderStatus", "UPDATED");
            ctx.putIfAbsent("statusLabel", "Updated");
        }

        ctx.putIfAbsent("currency", "INR");
        ctx.putIfAbsent("gateway", "Online Payment");
        ctx.putIfAbsent("gatewayPaymentId", firstString(ctx, List.of("paymentId", "gatewayOrderId")));
        ctx.putIfAbsent("orderDate", IST_DATE.format(Instant.now()));
        ctx.putIfAbsent("itemsSummary", "Handcrafted Mithila Atelier Pieces");
        ctx.putIfAbsent("itemsCount", 1);
        ctx.putIfAbsent("itemsHtmlRows",
                "<tr><td style=\"padding:12px 0;color:#e4e4e7;font-size:14px;\">MaithilHaat Curated Selection</td><td style=\"padding:12px 0;text-align:right;color:#ffffff;font-weight:600;\">₹"
                        + ctx.getOrDefault("amount", "0") + "</td></tr>");

        if (ctx.get("slug") != null) {
            ctx.put("productUrl", frontendUrl + "/product/" + ctx.get("slug"));
        } else {
            ctx.putIfAbsent("productUrl", frontendUrl + "/shop");
        }
        ctx.putIfAbsent("productName", firstString(ctx, List.of("name", "productName")));
        ctx.putIfAbsent("cartUrl", frontendUrl + "/cart");
        ctx.putIfAbsent("profileUrl", frontendUrl + "/profile");
        ctx.putIfAbsent("adminUrl", frontendUrl + "/admin");
        ctx.putIfAbsent("unsubscribeUrl", frontendUrl + "/profile");
        ctx.putIfAbsent("refundAmount", ctx.getOrDefault("amount", "0"));
        ctx.putIfAbsent("reason", "Not specified");
    }

    private String buildItemsSummary(List<OrderItemResponse> items) {
        StringBuilder sb = new StringBuilder();
        int limit = Math.min(items.size(), 3);
        for (int i = 0; i < limit; i++) {
            OrderItemResponse item = items.get(i);
            if (i > 0) sb.append(", ");
            sb.append(item.getQuantity()).append("x ").append(item.getProductName());
            if (item.getVariantLabel() != null && !item.getVariantLabel().isBlank()) {
                sb.append(" (").append(item.getVariantLabel()).append(")");
            }
        }
        if (items.size() > 3) {
            sb.append(" + ").append(items.size() - 3).append(" more");
        }
        return sb.toString();
    }

    private String buildItemsHtmlRows(List<OrderItemResponse> items) {
        StringBuilder sb = new StringBuilder();
        for (OrderItemResponse item : items) {
            String variant = (item.getVariantLabel() != null && !item.getVariantLabel().isBlank())
                    ? "<div style=\"color:#a1a1aa;font-size:12px;margin-top:2px;\">" + escapeHtml(item.getVariantLabel())
                            + " · Qty " + item.getQuantity() + "</div>"
                    : "<div style=\"color:#a1a1aa;font-size:12px;margin-top:2px;\">Qty " + item.getQuantity() + "</div>";

            sb.append("<tr>")
              .append("<td style=\"padding:12px 0;border-bottom:1px solid #27272a;color:#f4f4f5;font-size:14px;\">")
              .append("<div style=\"font-weight:600;\">").append(escapeHtml(item.getProductName())).append("</div>")
              .append(variant)
              .append("</td>")
              .append("<td style=\"padding:12px 0;border-bottom:1px solid #27272a;text-align:right;color:#ffffff;font-family:monospace;font-size:14px;font-weight:600;vertical-align:top;\">₹")
              .append(formatMoney(item.getTotalAmount()))
              .append("</td>")
              .append("</tr>");
        }
        return sb.toString();
    }

    private String formatAddress(OrderAddressResponse addr) {
        StringBuilder sb = new StringBuilder();
        if (addr.getAddressLine1() != null) sb.append(addr.getAddressLine1());
        if (addr.getAddressLine2() != null && !addr.getAddressLine2().isBlank()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(addr.getAddressLine2());
        }
        if (addr.getCity() != null) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(addr.getCity());
        }
        if (addr.getState() != null) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(addr.getState());
        }
        if (addr.getPostalCode() != null) sb.append(" - ").append(addr.getPostalCode());
        return sb.toString();
    }

    private String formatMoney(BigDecimal val) {
        if (val == null) return "0";
        NumberFormat fmt = NumberFormat.getNumberInstance(Locale.forLanguageTag("en-IN"));
        fmt.setMaximumFractionDigits(2);
        fmt.setMinimumFractionDigits(0);
        return fmt.format(val);
    }

    private String formatMoneyObject(Object val) {
        if (val instanceof BigDecimal bd) return formatMoney(bd);
        try {
            return formatMoney(new BigDecimal(String.valueOf(val).replace(",", "")));
        } catch (Exception e) {
            return String.valueOf(val);
        }
    }

    private String prettifyStatus(String status) {
        return switch (status.toUpperCase(Locale.ROOT)) {
            case "CONFIRMED", "ORDER_CONFIRMED" -> "Confirmed";
            case "PROCESSING", "ORDER_PROCESSING" -> "In Artisan Processing";
            case "PACKED", "ORDER_PACKED" -> "Packed & Ready for Dispatch";
            case "SHIPPED", "ORDER_SHIPPED" -> "Shipped from Studio";
            case "OUT_FOR_DELIVERY", "ORDER_OUT_FOR_DELIVERY" -> "Out for Delivery";
            case "DELIVERED", "ORDER_DELIVERED" -> "Delivered";
            case "CANCELLED", "ORDER_CANCELLED" -> "Cancelled";
            case "REFUNDED" -> "Refunded";
            case "EXPIRED" -> "Payment Session Expired";
            case "PAYMENT_SUCCESS" -> "Payment Verified";
            case "PAYMENT_FAILED", "ORDER_PAYMENT_FAILED" -> "Payment Failed";
            case "PENDING_PAYMENT", "ORDER_PAYMENT_PENDING" -> "Awaiting Payment";
            default -> status.replace('_', ' ');
        };
    }

    private String firstString(Map<String, Object> map, List<String> keys) {
        for (String key : keys) {
            String s = firstStringObj(map.get(key));
            if (s != null) return s;
        }
        return null;
    }

    private String firstStringObj(Object obj) {
        if (obj == null) return null;
        String s = String.valueOf(obj).trim();
        return (s.isEmpty() || "null".equalsIgnoreCase(s)) ? null : s;
    }

    private void putIfPresent(Map<String, Object> ctx, String key, Object value) {
        String s = firstStringObj(value);
        if (s != null) ctx.putIfAbsent(key, s);
    }

    private String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
