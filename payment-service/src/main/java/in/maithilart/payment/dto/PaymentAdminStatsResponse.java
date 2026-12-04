package in.maithilart.payment.dto;

import java.math.BigDecimal;

public class PaymentAdminStatsResponse {

	private long totalPayments;

	private long successPayments;

	private long pendingPayments;

	private long failedPayments;

	private BigDecimal totalAmount;

	public long getTotalPayments() {
		return totalPayments;
	}

	public void setTotalPayments(long totalPayments) {
		this.totalPayments = totalPayments;
	}

	public long getSuccessPayments() {
		return successPayments;
	}

	public void setSuccessPayments(long successPayments) {
		this.successPayments = successPayments;
	}

	public long getPendingPayments() {
		return pendingPayments;
	}

	public void setPendingPayments(long pendingPayments) {
		this.pendingPayments = pendingPayments;
	}

	public long getFailedPayments() {
		return failedPayments;
	}

	public void setFailedPayments(long failedPayments) {
		this.failedPayments = failedPayments;
	}

	public BigDecimal getTotalAmount() {
		return totalAmount;
	}

	public void setTotalAmount(BigDecimal totalAmount) {
		this.totalAmount = totalAmount;
	}
}
