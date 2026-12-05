package in.maithilart.inventory.service;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.exception.MaithilException;
import in.maithilart.inventory.dto.InventoryAdminStatsResponse;
import in.maithilart.inventory.dto.InventoryResponse;
import in.maithilart.inventory.dto.StockAdjustmentRequest;
import in.maithilart.inventory.dto.StockMovementResponse;
import in.maithilart.inventory.entity.StockMovement;
import in.maithilart.inventory.entity.VariantStock;
import in.maithilart.inventory.repository.StockMovementRepository;
import in.maithilart.inventory.repository.VariantStockRepository;
import jakarta.persistence.criteria.Predicate;

@Service
public class InventoryAdminService {

	private final VariantStockRepository stockRepository;
	private final StockMovementRepository movementRepository;
	private final Executor dbReadExecutor;

	@Autowired
	public InventoryAdminService(VariantStockRepository stockRepository,
			StockMovementRepository movementRepository,
			@Qualifier("maithilDbReadExecutor") Executor dbReadExecutor) {
		this.stockRepository = stockRepository;
		this.movementRepository = movementRepository;
		this.dbReadExecutor = dbReadExecutor != null ? dbReadExecutor : Runnable::run;
	}

	@Transactional(readOnly = true)
	public Page<InventoryResponse> findStocks(String status, String query, int threshold, int page, int size,
			String sortBy, String direction) {
		return stockRepository.findAll(stockSpecification(status, query, threshold), pageable(page, size, sortBy, direction))
				.map(this::mapStock);
	}

	public InventoryAdminStatsResponse stats(int threshold) {
		int safeThreshold = Math.max(threshold, 1);
		var fTotal = CompletableFuture.supplyAsync(stockRepository::count, dbReadExecutor);
		var fLow = CompletableFuture.supplyAsync(
				() -> stockRepository.countByAvailableQuantityLessThanEqual(safeThreshold), dbReadExecutor);
		var fOut = CompletableFuture.supplyAsync(
				() -> stockRepository.countByAvailableQuantity(0), dbReadExecutor);
		var fReserved = CompletableFuture.supplyAsync(
				() -> stockRepository.countByReservedQuantityGreaterThan(0), dbReadExecutor);

		CompletableFuture.allOf(fTotal, fLow, fOut, fReserved).join();

		InventoryAdminStatsResponse response = new InventoryAdminStatsResponse();
		response.setTotalVariants(fTotal.join());
		response.setLowStockVariants(fLow.join());
		response.setOutOfStockVariants(fOut.join());
		response.setReservedVariants(fReserved.join());
		return response;
	}

	@Transactional
	public InventoryResponse adjustStock(UUID variantId, StockAdjustmentRequest request, String adjustedBy) {
		if (request.getQuantityDelta() == 0) {
			throw new MaithilException(MaithilConstants.INVALID_REQUEST, "Quantity delta should not be zero");
		}

		VariantStock stock = stockRepository.findByVariantId(variantId)
				.orElseThrow(() -> new MaithilException(MaithilConstants.FAILED_STATUS, "Stock record not found"));

		int availableBefore = stock.getAvailableQuantity() == null ? 0 : stock.getAvailableQuantity();
		int reservedBefore = stock.getReservedQuantity() == null ? 0 : stock.getReservedQuantity();
		int availableAfter = availableBefore + request.getQuantityDelta();

		if (availableAfter < 0) {
			throw new MaithilException(MaithilConstants.INVALID_REQUEST, "Available stock cannot go below zero");
		}

		stock.setAvailableQuantity(availableAfter);
		VariantStock saved = stockRepository.save(stock);

		StockMovement movement = new StockMovement();
		movement.setMovementId(UUID.randomUUID());
		movement.setProductId(saved.getProductId());
		movement.setVariantId(saved.getVariantId());
		movement.setMovementType("MANUAL_ADJUSTMENT");
		movement.setQuantityDelta(request.getQuantityDelta());
		movement.setAvailableBefore(availableBefore);
		movement.setAvailableAfter(availableAfter);
		movement.setReservedBefore(reservedBefore);
		movement.setReservedAfter(saved.getReservedQuantity() == null ? 0 : saved.getReservedQuantity());
		movement.setReason(request.getReason());
		movement.setAdjustedBy(adjustedBy);
		movementRepository.save(movement);

		return mapStock(saved);
	}

	@Transactional(readOnly = true)
	public Page<StockMovementResponse> findMovements(UUID variantId, UUID productId, UUID orderId, String movementGroup,
			String query, int page, int size, String sortBy, String direction) {
		return movementRepository.findAll(movementSpecification(variantId, productId, orderId, movementGroup, query),
				pageable(page, size, sortBy, direction)).map(this::mapMovement);
	}

	private Specification<VariantStock> stockSpecification(String status, String query, int threshold) {
		return (root, cq, cb) -> {
			Predicate predicate = cb.conjunction();
			int safeThreshold = Math.max(threshold, 1);

			if ("LOW_STOCK".equalsIgnoreCase(status)) {
				predicate = cb.and(predicate, cb.lessThanOrEqualTo(root.get("availableQuantity"), safeThreshold),
						cb.greaterThan(root.get("availableQuantity"), 0));
			} else if ("OUT_OF_STOCK".equalsIgnoreCase(status)) {
				predicate = cb.and(predicate, cb.equal(root.get("availableQuantity"), 0));
			} else if ("RESERVED".equalsIgnoreCase(status)) {
				predicate = cb.and(predicate, cb.greaterThan(root.get("reservedQuantity"), 0));
			}

			if (StringUtils.hasText(query)) {
				String trimmed = query.trim();
				String like = "%" + trimmed.toLowerCase(Locale.ROOT) + "%";
				Predicate textPredicate = cb.like(cb.lower(root.get("warehouseCode")), like);
				Optional<UUID> uuid = parseUuid(trimmed);
				if (uuid.isPresent()) {
					UUID value = uuid.get();
					textPredicate = cb.or(textPredicate, cb.equal(root.get("variantId"), value),
							cb.equal(root.get("productId"), value), cb.equal(root.get("id"), value));
				}
				predicate = cb.and(predicate, textPredicate);
			}

			return predicate;
		};
	}

	private Specification<StockMovement> movementSpecification(UUID variantId, UUID productId, UUID orderId,
			String movementGroup, String query) {
		return (root, cq, cb) -> {
			Predicate predicate = cb.conjunction();

			if (variantId != null) {
				predicate = cb.and(predicate, cb.equal(root.get("variantId"), variantId));
			}

			if (productId != null) {
				predicate = cb.and(predicate, cb.equal(root.get("productId"), productId));
			}

			if (orderId != null) {
				predicate = cb.and(predicate, cb.equal(root.get("orderId"), orderId));
			}

			if (StringUtils.hasText(movementGroup) && !"ALL".equalsIgnoreCase(movementGroup)) {
				String group = movementGroup.trim().toUpperCase(Locale.ROOT);
				if ("STOCK_OUT".equals(group)) {
					predicate = cb.and(predicate, root.get("movementType").in("ORDER_RESERVED",
							"PAYMENT_CONFIRMED_DEDUCTION"));
				} else if ("REAVAILABLE".equals(group)) {
					predicate = cb.and(predicate, cb.or(root.get("movementType").in("ORDER_RELEASED",
							"STOCK_REAVAILABLE", "BATCH_REAVAILABLE"), cb.greaterThan(root.get("quantityDelta"), 0)));
				} else if ("MANUAL".equals(group)) {
					predicate = cb.and(predicate, cb.equal(root.get("movementType"), "MANUAL_ADJUSTMENT"));
				} else if ("SYNC".equals(group)) {
					predicate = cb.and(predicate, root.get("movementType").in("INITIAL_STOCK",
							"PRODUCT_UPDATED_STOCK_SYNC"));
				}
			}

			if (StringUtils.hasText(query)) {
				String trimmed = query.trim();
				String like = "%" + trimmed.toLowerCase(Locale.ROOT) + "%";
				Predicate textPredicate = cb.or(cb.like(cb.lower(root.get("movementType")), like),
						cb.like(cb.lower(root.get("reason")), like), cb.like(cb.lower(root.get("adjustedBy")), like));
				Optional<UUID> uuid = parseUuid(trimmed);
				if (uuid.isPresent()) {
					UUID value = uuid.get();
					textPredicate = cb.or(textPredicate, cb.equal(root.get("variantId"), value),
							cb.equal(root.get("productId"), value), cb.equal(root.get("orderId"), value),
							cb.equal(root.get("movementId"), value));
				}
				predicate = cb.and(predicate, textPredicate);
			}

			return predicate;
		};
	}

	private Pageable pageable(int page, int size, String sortBy, String direction) {
		int safePage = Math.max(page, 0);
		int safeSize = Math.min(Math.max(size, 1), 100);
		String safeSort = StringUtils.hasText(sortBy) ? sortBy : "updatedAt";
		Sort sort = Sort.by("asc".equalsIgnoreCase(direction) ? Sort.Direction.ASC : Sort.Direction.DESC, safeSort);
		return PageRequest.of(safePage, safeSize, sort);
	}

	private Optional<UUID> parseUuid(String value) {
		try {
			return Optional.of(UUID.fromString(value));
		} catch (IllegalArgumentException ex) {
			return Optional.empty();
		}
	}

	private InventoryResponse mapStock(VariantStock stock) {
		return new InventoryResponse(stock.getVariantId(), stock.getProductId(), stock.getAvailableQuantity(),
				stock.getReservedQuantity(), stock.getWarehouseCode(), stock.getUpdatedAt());
	}

	private StockMovementResponse mapMovement(StockMovement movement) {
		StockMovementResponse response = new StockMovementResponse();
		response.setMovementId(movement.getMovementId());
		response.setProductId(movement.getProductId());
		response.setVariantId(movement.getVariantId());
		response.setOrderId(movement.getOrderId());
		response.setMovementType(movement.getMovementType());
		response.setQuantityDelta(movement.getQuantityDelta());
		response.setAvailableBefore(movement.getAvailableBefore());
		response.setAvailableAfter(movement.getAvailableAfter());
		response.setReservedBefore(movement.getReservedBefore());
		response.setReservedAfter(movement.getReservedAfter());
		response.setReason(movement.getReason());
		response.setAdjustedBy(movement.getAdjustedBy());
		response.setCreatedAt(movement.getCreatedAt());
		return response;
	}
}
