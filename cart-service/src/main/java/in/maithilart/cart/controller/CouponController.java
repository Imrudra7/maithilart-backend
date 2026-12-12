package in.maithilart.cart.controller;

import in.maithilart.cart.entity.Coupon;
import in.maithilart.cart.service.CouponService;
import in.maithilart.common.dto.MaithilResponse;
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

    public CouponController(CouponService couponService) {
        this.couponService = couponService;
    }

    @PostMapping("/cart/api/coupons/validate")
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public ResponseEntity<MaithilResponse<Map<String, Object>>> validateCoupon(
            @RequestBody Map<String, Object> body) {
        String code = body.get("code") != null ? String.valueOf(body.get("code")) : "";
        BigDecimal amount = body.get("orderAmount") != null
                ? new BigDecimal(String.valueOf(body.get("orderAmount")))
                : BigDecimal.ZERO;
        Map<String, Object> result = couponService.validateCoupon(code, amount);
        return ResponseEntity.ok(MaithilResponse.success("COUPON_VALID", String.valueOf(result.get("message")), result));
    }

    @GetMapping("/cart/api/admin/coupons")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<MaithilResponse<List<Coupon>>> listCoupons() {
        return ResponseEntity.ok(MaithilResponse.success("COUPONS_FETCHED", "Coupons fetched", couponService.listAll()));
    }

    @PostMapping("/cart/api/admin/coupons")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<MaithilResponse<Coupon>> createCoupon(@RequestBody Coupon request) {
        Coupon created = couponService.createCoupon(request);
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
