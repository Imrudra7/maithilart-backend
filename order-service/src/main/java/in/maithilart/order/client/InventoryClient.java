package in.maithilart.order.client;

import java.util.List;
import java.util.UUID;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.order.client.dto.InventoryStockResponse;
import in.maithilart.order.config.FeignConfig;

@Component
@FeignClient(name = "inventory-service", url = "${inventory.service.url:http://localhost:8089}", configuration = FeignConfig.class)
public interface InventoryClient {

	@PostMapping("/inventory/api/internal/variants/stock/bulk")
	MaithilResponse<List<InventoryStockResponse>> getBulkStocks(@RequestBody List<UUID> variantIds);
}
