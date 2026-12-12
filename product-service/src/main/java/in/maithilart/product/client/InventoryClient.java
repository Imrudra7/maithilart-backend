package in.maithilart.product.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import in.maithilart.product.config.FeignConfig;
import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.product.client.dto.InventoryResponse;

import java.util.List;
import java.util.UUID;

@Component
@FeignClient(name = "inventory-service", url = "${inventory.service.url}", configuration = FeignConfig.class, primary = false)
public interface InventoryClient {

	@PostMapping("/inventory/api/internal/variants/stock/bulk")
	MaithilResponse<List<InventoryResponse>> getBulkStocks(@RequestBody List<UUID> variantIds);
}