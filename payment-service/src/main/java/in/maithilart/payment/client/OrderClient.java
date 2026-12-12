package in.maithilart.payment.client;

import java.util.UUID;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;

import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.payment.client.dto.OrderResponse;
import in.maithilart.payment.config.FeignConfig;

@Component
@FeignClient(name = "order-service", url = "${order.service.url}", configuration = FeignConfig.class, primary = false)
public interface OrderClient {

	@GetMapping("/order/api/internal/{orderId}")
	MaithilResponse<OrderResponse> getOrder(@PathVariable UUID orderId);

	@PutMapping("/order/api/internal/{orderId}/status")
	MaithilResponse<OrderResponse> updateOrderStatus(@PathVariable UUID orderId, @RequestParam String status);

	@PutMapping("/order/api/internal/{orderId}/status")
	MaithilResponse<OrderResponse> updateOrderStatus(@PathVariable UUID orderId,
			@RequestParam String status,
			@RequestParam("paymentStatus") String paymentStatus);

}