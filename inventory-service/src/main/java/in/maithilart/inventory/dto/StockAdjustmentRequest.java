package in.maithilart.inventory.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class StockAdjustmentRequest {

	@NotNull
	private Integer quantityDelta;

	@NotBlank
	private String reason;

	public Integer getQuantityDelta() {
		return quantityDelta;
	}

	public void setQuantityDelta(Integer quantityDelta) {
		this.quantityDelta = quantityDelta;
	}

	public String getReason() {
		return reason;
	}

	public void setReason(String reason) {
		this.reason = reason;
	}
}
