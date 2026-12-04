package in.maithilart.payment.dto;


import java.math.BigDecimal;
import java.time.OffsetDateTime;

public class UPIPaymentResponse {

    private String providerOrderId;

    private String clientOrderId;

    private BigDecimal amount;

    private String currency;

    private String status;

    private String paymentUrl;

    private String upiIntent;

    private OffsetDateTime expiresAt;

	public String getProviderOrderId() {
		return providerOrderId;
	}

	public void setProviderOrderId(String providerOrderId) {
		this.providerOrderId = providerOrderId;
	}

	public String getClientOrderId() {
		return clientOrderId;
	}

	public void setClientOrderId(String clientOrderId) {
		this.clientOrderId = clientOrderId;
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

	public String getStatus() {
		return status;
	}

	public void setStatus(String status) {
		this.status = status;
	}

	public String getPaymentUrl() {
		return paymentUrl;
	}

	public void setPaymentUrl(String paymentUrl) {
		this.paymentUrl = paymentUrl;
	}

	public String getUpiIntent() {
		return upiIntent;
	}

	public void setUpiIntent(String upiIntent) {
		this.upiIntent = upiIntent;
	}

	public OffsetDateTime getExpiresAt() {
		return expiresAt;
	}

	public void setExpiresAt(OffsetDateTime expiresAt) {
		this.expiresAt = expiresAt;
	}

    // Getters and Setters
    
    
    
}
