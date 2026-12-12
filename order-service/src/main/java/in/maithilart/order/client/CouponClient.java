package in.maithilart.order.client;

import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.order.config.FeignConfig;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Map;

@FeignClient(name = "cart-coupon-service", url = "${cart.service.url}", configuration = FeignConfig.class)
public interface CouponClient {

    @PostMapping("/cart/api/internal/coupons/redeem")
    MaithilResponse<Map<String, Object>> redeemCoupon(@RequestBody Map<String, Object> body);
}
