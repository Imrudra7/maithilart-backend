package in.maithilart.cart.repository;

import in.maithilart.cart.entity.CouponUsage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CouponUsageRepository extends JpaRepository<CouponUsage, UUID> {

    long countByCouponIdAndUserId(UUID couponId, String userId);

    boolean existsByCouponIdAndOrderId(UUID couponId, String orderId);
}
