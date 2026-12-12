package in.maithilart.order.client;


import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.order.client.dto.CartResponse;
import in.maithilart.order.config.FeignConfig;

@Component
@FeignClient(name = "cart-service", url = "${cart.service.url}", configuration = FeignConfig.class, primary = false)
public interface CartClient {

	@GetMapping("/cart/api/internal/{userId}")
	public MaithilResponse<CartResponse> checkoutCart(@PathVariable String userId);

	@DeleteMapping("/cart/api/internal/all/{userId}")
	public MaithilResponse<CartResponse> clearCart(@PathVariable String userId);
	

}