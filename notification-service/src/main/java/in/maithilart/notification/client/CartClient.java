package in.maithilart.notification.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.notification.client.dto.CartResponse;
import in.maithilart.notification.config.FeignConfig;


@FeignClient(name = "cart-service", url = "${cart.service.url}", configuration = FeignConfig.class)
public interface CartClient {

	@GetMapping("/cart/api/internal/{userId}")
	public MaithilResponse<CartResponse> checkoutCart(@PathVariable String userId);

	@DeleteMapping("/cart/api/internal/all/{userId}")
	public MaithilResponse<CartResponse> clearCart(@PathVariable String userId);
	

}
