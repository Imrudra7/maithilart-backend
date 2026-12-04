package in.maithilart.payment.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public class PaymentResponse {

    private UUID paymentId;

    private UUID orderId;
    
    private UUID userId;

    private String status;

    private BigDecimal amount;

    private String currency;

    private String gateway;
    
    private String razorpayKey;

    private String gatewayOrderId;

    private String gatewayPaymentId;

    private Instant createdAt;

    private Instant updatedAt;
    
    private UPIPaymentResponse upiPaymentResponse;

    public UUID getPaymentId() {
        return paymentId;
    }

    public void setPaymentId(UUID paymentId) {
        this.paymentId = paymentId;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public void setOrderId(UUID orderId) {
        this.orderId = orderId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public String getGateway() {
        return gateway;
    }

    public void setGateway(String gateway) {
        this.gateway = gateway;
    }

    public String getGatewayOrderId() {
        return gatewayOrderId;
    }

    public void setGatewayOrderId(String gatewayOrderId) {
        this.gatewayOrderId = gatewayOrderId;
    }

    public String getGatewayPaymentId() {
        return gatewayPaymentId;
    }

    public void setGatewayPaymentId(String gatewayPaymentId) {
        this.gatewayPaymentId = gatewayPaymentId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

	public String getRazorpayKey() {
		return razorpayKey;
	}

	public void setRazorpayKey(String razorpayKey) {
		this.razorpayKey = razorpayKey;
	}

	public UUID getUserId() {
		return userId;
	}

	public void setUserId(UUID userId) {
		this.userId = userId;
	}

	public UPIPaymentResponse getUpiPaymentResponse() {
		return upiPaymentResponse;
	}

	public void setUpiPaymentResponse(UPIPaymentResponse upiPaymentResponse) {
		this.upiPaymentResponse = upiPaymentResponse;
	}
}