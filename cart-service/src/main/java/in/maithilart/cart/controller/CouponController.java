package in.maithilart.cart.controller;

import in.maithilart.cart.dto.CreateCouponRequest;
import in.maithilart.cart.entity.Coupon;
import in.maithilart.cart.service.CouponService;
import in.maithilart.common.context.provider.CurrentUserProvider;
import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.common.security.MaithilPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
public class CouponController {

    private final CouponService couponService;
    private final CurrentUserProvider currentUserProvider;

    public CouponController(CouponService couponService, CurrentUserProvider currentUserProvider) {
        this.couponService = couponService;
        this.currentUserProvider = currentUserProvider;
    }

    @PostMapping("/cart/api/coupons/validate")
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public ResponseEntity<MaithilResponse<Map<String, Object>>> validateCoupon(
            @RequestBody Map<String, Object> body) {
        String code = body.get("code") != null ? String.valueOf(body.get("code")) : "";
        BigDecimal amount = body.get("orderAmount") != null
                ? new BigDecimal(String.valueOf(body.get("orderAmount")))
                : BigDecimal.ZERO;
        String userId = null;
        try {
            MaithilPrincipal principal = currentUserProvider.getCurrentUser();
            if (principal != null) {
                userId = principal.getUserId();
            }
        } catch (Exception ignored) {
        }
        Map<String, Object> result = couponService.validateCoupon(code, amount, userId);
        return ResponseEntity.ok(MaithilResponse.success("COUPON_VALID", String.valueOf(result.get("message")), result));
    }

    @PostMapping("/cart/api/internal/coupons/redeem")
    public ResponseEntity<MaithilResponse<Map<String, Object>>> redeemCouponInternal(
            @RequestBody Map<String, Object> body) {
        String code = body.get("code") != null ? String.valueOf(body.get("code")) : "";
        BigDecimal amount = body.get("orderAmount") != null
                ? new BigDecimal(String.valueOf(body.get("orderAmount")))
                : BigDecimal.ZERO;
        String userId = body.get("userId") != null ? String.valueOf(body.get("userId")) : null;
        String orderId = body.get("orderId") != null ? String.valueOf(body.get("orderId")) : null;
        Map<String, Object> result = couponService.redeemCoupon(code, amount, userId, orderId);
        return ResponseEntity.ok(MaithilResponse.success("COUPON_REDEEMED", String.valueOf(result.get("message")), result));
    }

    @GetMapping("/cart/api/admin/coupons")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<MaithilResponse<List<Coupon>>> listCoupons() {
        return ResponseEntity.ok(MaithilResponse.success("COUPONS_FETCHED", "Coupons fetched", couponService.listAll()));
    }

    @PostMapping("/cart/api/admin/coupons")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<MaithilResponse<Coupon>> createCoupon(@RequestBody CreateCouponRequest request) {
        Coupon coupon = new Coupon();
        coupon.setCode(request.getCode());
        coupon.setDiscountType(request.getDiscountType());
        coupon.setDiscountValue(request.getDiscountValue());
        coupon.setMinOrderAmount(request.getMinOrderAmount());
        coupon.setMaxDiscountAmount(request.getMaxDiscountAmount());
        coupon.setExpiresAt(request.getExpiresAt());
        if (request.getActive() != null) {
            coupon.setActive(request.getActive());
        }
        Coupon created = couponService.createCoupon(coupon);
        return ResponseEntity.ok(MaithilResponse.success("COUPON_CREATED", "Coupon created", created));
    }

    @PatchMapping("/cart/api/admin/coupons/{id}/toggle")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<MaithilResponse<Coupon>> toggleCoupon(@PathVariable UUID id) {
        Coupon updated = couponService.toggleActive(id);
        return ResponseEntity.ok(MaithilResponse.success("COUPON_UPDATED", "Coupon status updated", updated));
    }

    @DeleteMapping("/cart/api/admin/coupons/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<MaithilResponse<Void>> deleteCoupon(@PathVariable UUID id) {
        couponService.deleteCoupon(id);
        return ResponseEntity.ok(MaithilResponse.success("COUPON_DELETED", "Coupon deleted", null));
    }
}
