package in.maithilart.inventory.entity;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

@Entity
@Table(name = "stock_movements", schema = "inventory", indexes = {
		@Index(name = "idx_stock_movement_variant", columnList = "variant_id"),
		@Index(name = "idx_stock_movement_product", columnList = "product_id"),
		@Index(name = "idx_stock_movement_order", columnList = "order_id"),
		@Index(name = "idx_stock_movement_created", columnList = "created_at")
})
public class StockMovement {

	@Id
	private UUID movementId;

	@Column(name = "variant_id", nullable = false)
	private UUID variantId;

	@Column(name = "product_id", nullable = false)
	private UUID productId;

	@Column(name = "order_id")
	private UUID orderId;

	@Column(name = "movement_type", nullable = false)
	private String movementType;

	@Column(name = "quantity_delta", nullable = false)
	private Integer quantityDelta;

	@Column(name = "available_before", nullable = false)
	private Integer availableBefore;

	@Column(name = "available_after", nullable = false)
	private Integer availableAfter;

	@Column(name = "reserved_before", nullable = false)
	private Integer reservedBefore;

	@Column(name = "reserved_after", nullable = false)
	private Integer reservedAfter;

	@Column(name = "reason", length = 500)
	private String reason;

	@Column(name = "adjusted_by")
	private String adjustedBy;

	@CreationTimestamp
	@Column(name = "created_at", updatable = false)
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
}
