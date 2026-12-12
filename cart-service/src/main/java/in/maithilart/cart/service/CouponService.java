package in.maithilart.cart.service;

import in.maithilart.cart.entity.Coupon;
import in.maithilart.cart.repository.CouponRepository;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.exception.MaithilException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class CouponService {

    private final CouponRepository couponRepository;

    public CouponService(CouponRepository couponRepository) {
        this.couponRepository = couponRepository;
    }

    @Transactional(readOnly = true)
    public List<Coupon> listAll() {
        return couponRepository.findAllByOrderByCreatedAtDesc();
    }

    @Transactional
    public Coupon createCoupon(Coupon req) {
        if (req.getCode() == null || req.getCode().isBlank()) {
            throw new MaithilException(MaithilConstants.INVALID_DATA, "Coupon code is required");
        }
        String code = req.getCode().trim().toUpperCase(Locale.ROOT);
        if (couponRepository.findByCodeIgnoreCase(code).isPresent()) {
            throw new MaithilException(MaithilConstants.INVALID_DATA, "Coupon code already exists: " + code);
        }
        String type = req.getDiscountType() != null ? req.getDiscountType().trim().toUpperCase(Locale.ROOT) : "FLAT";
        if (!"FLAT".equals(type) && !"PERCENT".equals(type)) {
            throw new MaithilException(MaithilConstants.INVALID_DATA, "discountType must be FLAT or PERCENT");
        }
        if (req.getDiscountValue() == null || req.getDiscountValue().compareTo(BigDecimal.ZERO) <= 0) {
            throw new MaithilException(MaithilConstants.INVALID_DATA, "discountValue must be greater than 0");
        }

        Coupon c = new Coupon();
        c.setCode(code);
        c.setDiscountType(type);
        c.setDiscountValue(req.getDiscountValue());
        c.setMinOrderAmount(req.getMinOrderAmount() != null ? req.getMinOrderAmount() : BigDecimal.ZERO);
        c.setMaxDiscountAmount(req.getMaxDiscountAmount());
        c.setMaxUsage(req.getMaxUsage());
        c.setExpiresAt(req.getExpiresAt());
        c.setActive(true);
        return couponRepository.save(c);
    }

    @Transactional
    public Coupon toggleActive(UUID id) {
        Coupon c = couponRepository.findById(id)
                .orElseThrow(() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND, "Coupon not found"));
        c.setActive(!c.isActive());
        return couponRepository.save(c);
    }

    @Transactional
    public void deleteCoupon(UUID id) {
        if (!couponRepository.existsById(id)) {
            throw new MaithilException(MaithilConstants.DATA_NOT_FOUND, "Coupon not found");
        }
        couponRepository.deleteById(id);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> validateCoupon(String rawCode, BigDecimal orderAmount) {
        if (rawCode == null || rawCode.isBlank()) {
            throw new MaithilException(MaithilConstants.INVALID_DATA, "Please enter a coupon code");
        }
        BigDecimal amount = orderAmount != null ? orderAmount : BigDecimal.ZERO;
        Coupon coupon = couponRepository.findByCodeIgnoreCase(rawCode.trim())
                .orElseThrow(() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND, "Invalid coupon code"));

        if (!coupon.isActive()) {
            throw new MaithilException(MaithilConstants.INVALID_DATA, "This coupon is no longer active");
        }
        if (coupon.getExpiresAt() != null && coupon.getExpiresAt().isBefore(Instant.now())) {
            throw new MaithilException(MaithilConstants.INVALID_DATA, "This coupon has expired");
        }
        if (coupon.getMaxUsage() != null && coupon.getUsageCount() >= coupon.getMaxUsage()) {
            throw new MaithilException(MaithilConstants.INVALID_DATA, "This coupon usage limit has been reached");
        }
        if (coupon.getMinOrderAmount() != null && amount.compareTo(coupon.getMinOrderAmount()) < 0) {
            throw new MaithilException(MaithilConstants.INVALID_DATA,
                    "Minimum order amount of ₹" + coupon.getMinOrderAmount().toPlainString() + " required");
        }

        BigDecimal discount;
        if ("PERCENT".equals(coupon.getDiscountType())) {
            discount = amount.multiply(coupon.getDiscountValue())
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            if (coupon.getMaxDiscountAmount() != null && discount.compareTo(coupon.getMaxDiscountAmount()) > 0) {
                discount = coupon.getMaxDiscountAmount();
            }
        } else {
            discount = coupon.getDiscountValue();
        }
        if (discount.compareTo(amount) > 0) {
            discount = amount;
        }
        BigDecimal finalAmount = amount.subtract(discount).max(BigDecimal.ZERO);

        return Map.of(
                "valid", true,
                "code", coupon.getCode(),
                "discountType", coupon.getDiscountType(),
                "discountAmount", discount,
                "finalAmount", finalAmount,
                "message", "Coupon " + coupon.getCode() + " applied! You save ₹" + discount.toPlainString()
        );
    }
}
