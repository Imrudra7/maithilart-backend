package in.maithilart.inventory.dto;

import java.time.Instant;
import java.util.UUID;

public class StockMovementResponse {

	private UUID movementId;

	private UUID variantId;

	private UUID productId;

	private UUID orderId;

	private String movementType;

	private Integer quantityDelta;

	private Integer availableBefore;

	private Integer availableAfter;

	private Integer reservedBefore;

	private Integer reservedAfter;

	private String reason;

	private String adjustedBy;

	private Instant createdAt;

	public UUID getMovementId() {
		return movementId;
	}

	public void setMovementId(UUID movementId) {
		this.movementId = movementId;
	}

	public UUID getVariantId() {
		return variantId;
	}

	public void setVariantId(UUID variantId) {
		this.variantId = variantId;
	}

	public UUID getProductId() {
		return productId;
	}

	public void setProductId(UUID productId) {
		this.productId = productId;
	}

	public UUID getOrderId() {
		return orderId;
	}

	public void setOrderId(UUID orderId) {
		this.orderId = orderId;
	}

	public String getMovementType() {
		return movementType;
	}

	public void setMovementType(String movementType) {
		this.movementType = movementType;
	}

	public Integer getQuantityDelta() {
		return quantityDelta;
	}

	public void setQuantityDelta(Integer quantityDelta) {
		this.quantityDelta = quantityDelta;
	}

	public Integer getAvailableBefore() {
		return availableBefore;
	}

	public void setAvailableBefore(Integer availableBefore) {
		this.availableBefore = availableBefore;
	}

	public Integer getAvailableAfter() {
		return availableAfter;
	}

	public void setAvailableAfter(Integer availableAfter) {
		this.availableAfter = availableAfter;
	}

	public Integer getReservedBefore() {
		return reservedBefore;
	}

	public void setReservedBefore(Integer reservedBefore) {
		this.reservedBefore = reservedBefore;
	}

	public Integer getReservedAfter() {
		return reservedAfter;
	}

	public void setReservedAfter(Integer reservedAfter) {
		this.reservedAfter = reservedAfter;
	}

	public String getReason() {
		return reason;
	}

	public void setReason(String reason) {
		this.reason = reason;
	}

	public String getAdjustedBy() {
		return adjustedBy;
	}

	public void setAdjustedBy(String adjustedBy) {
		this.adjustedBy = adjustedBy;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(Instant createdAt) {
		this.createdAt = createdAt;
	}
}
