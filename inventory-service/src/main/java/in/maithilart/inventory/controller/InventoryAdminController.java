package in.maithilart.inventory.controller;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.common.security.MaithilPrincipal;
import in.maithilart.inventory.dto.InventoryAdminStatsResponse;
import in.maithilart.inventory.dto.InventoryResponse;
import in.maithilart.inventory.dto.StockAdjustmentRequest;
import in.maithilart.inventory.dto.StockMovementResponse;
import in.maithilart.inventory.service.InventoryAdminService;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/inventory/api/admin")
public class InventoryAdminController {

	private final InventoryAdminService inventoryAdminService;

	public InventoryAdminController(InventoryAdminService inventoryAdminService) {
		this.inventoryAdminService = inventoryAdminService;
	}

	@GetMapping("/stocks")
	public ResponseEntity<MaithilResponse<Page<InventoryResponse>>> getStocks(
			@RequestParam(required = false) String status,
			@RequestParam(required = false) String query,
			@RequestParam(defaultValue = "5") int threshold,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			@RequestParam(defaultValue = "updatedAt") String sortBy,
			@RequestParam(defaultValue = "desc") String direction) {
		return ResponseEntity.ok(MaithilResponse.success("INVENTORY_STOCKS_FETCHED",
				"Inventory stocks fetched successfully",
				inventoryAdminService.findStocks(status, query, threshold, page, size, sortBy, direction)));
	}

	@GetMapping("/stats")
	public ResponseEntity<MaithilResponse<InventoryAdminStatsResponse>> getStats(
			@RequestParam(defaultValue = "5") int threshold) {
		return ResponseEntity.ok(MaithilResponse.success("INVENTORY_STATS_FETCHED",
				"Inventory stats fetched successfully",
				inventoryAdminService.stats(threshold)));
	}

	@PatchMapping("/stocks/{variantId}/adjust")
	public ResponseEntity<MaithilResponse<InventoryResponse>> adjustStock(@PathVariable UUID variantId,
			@Valid @RequestBody StockAdjustmentRequest request, Authentication authentication) {
		return ResponseEntity.ok(MaithilResponse.success("INVENTORY_STOCK_ADJUSTED",
				"Inventory stock adjusted successfully",
				inventoryAdminService.adjustStock(variantId, request, adjustedBy(authentication))));
	}

	@GetMapping("/movements")
	public ResponseEntity<MaithilResponse<Page<StockMovementResponse>>> getMovements(
			@RequestParam(required = false) UUID variantId,
			@RequestParam(required = false) UUID productId,
			@RequestParam(required = false) UUID orderId,
			@RequestParam(required = false) String movementGroup,
			@RequestParam(required = false) String query,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			@RequestParam(defaultValue = "createdAt") String sortBy,
			@RequestParam(defaultValue = "desc") String direction) {
		return ResponseEntity.ok(MaithilResponse.success("INVENTORY_MOVEMENTS_FETCHED",
				"Inventory movements fetched successfully",
				inventoryAdminService.findMovements(variantId, productId, orderId, movementGroup, query, page, size,
						sortBy, direction)));
	}

	private String adjustedBy(Authentication authentication) {
		if (authentication == null || authentication.getPrincipal() == null) {
			return "SYSTEM";
		}
		Object principal = authentication.getPrincipal();
		if (principal instanceof MaithilPrincipal maithilPrincipal) {
			return maithilPrincipal.getEmail();
		}
		return String.valueOf(principal);
	}
}
