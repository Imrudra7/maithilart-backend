package in.maithilart.payment.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;

public class CreatePaymentRequest {

	@NotNull
	private UUID orderId;

	public UUID getOrderId() {
		return orderId;
	}

	public void setOrderId(UUID orderId) {
		this.orderId = orderId;
	}
}