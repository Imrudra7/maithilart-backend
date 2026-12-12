package in.maithilart.cart.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
    name = "coupon_usages",
    schema = "cart",
    indexes = {
        @Index(name = "idx_coupon_usage_coupon_user", columnList = "coupon_id, user_id"),
        @Index(name = "idx_coupon_usage_order", columnList = "order_id")
    }
)
public class CouponUsage {

    @Id
    @GeneratedValue
    @Column(updatable = false, nullable = false)
    private UUID id;

    @Column(name = "coupon_id", nullable = false)
    private UUID couponId;

    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    @Column(name = "order_id", nullable = false, length = 64)
    private String orderId;

    @CreationTimestamp
    @Column(name = "used_at", updatable = false)
    private Instant usedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getCouponId() { return couponId; }
    public void setCouponId(UUID couponId) { this.couponId = couponId; }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }

    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }

    public Instant getUsedAt() { return usedAt; }
}
