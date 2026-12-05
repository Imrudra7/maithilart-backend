package in.maithilart.common.idempotency;

import java.time.Instant;

import in.maithilart.common.constants.MaithilConstants.IdempotencyStatus;

public class IdempotencyRecord {

	private IdempotencyStatus status;

	private Object response;

	private int statusCode;

	private String requestHash;

	private Instant createdAt;

	public IdempotencyStatus getStatus() {
		return status;
	}

	public void setStatus(IdempotencyStatus status) {
		this.status = status;
	}

	public Object getResponse() {
		return response;
	}

	public void setResponse(Object response) {
		this.response = response;
	}

	public int getStatusCode() {
		return statusCode;
	}

	public void setStatusCode(int statusCode) {
		this.statusCode = statusCode;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(Instant createdAt) {
		this.createdAt = createdAt;
	}

	public String getRequestHash() {
		return requestHash;
	}

	public void setRequestHash(String requestHash) {
		this.requestHash = requestHash;
	}

}
