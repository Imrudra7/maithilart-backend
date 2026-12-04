package in.maithilart.maithileventbus.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.*;

@Entity
@Table(name = "delivery", schema = "communicator", uniqueConstraints = {
		@UniqueConstraint(columnNames = { "event_id", "subscription_id" }) })
public class CommunicatorDelivery {

	@Id
	@Column(name = "delivery_id", nullable = false, updatable = false)
	private UUID deliveryId;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "event_id", nullable = false)
	private CommunicatorEvent event;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "subscription_id", nullable = false)
	private CommunicatorSubscription subscription;

	@Column(name = "status", nullable = false, length = 30)
	private String status;

	@Column(name = "attempt_count", nullable = false)
	private Integer attemptCount;

	@Column(name = "max_retry", nullable = false)
	private Integer maxRetry;

	@Column(name = "next_retry_at", nullable = false)
	private Instant nextRetryAt;

	@Column(name = "last_attempted_at")
	private Instant lastAttemptedAt;

	@Column(name = "processed_at")
	private Instant processedAt;

	@Column(name = "error_message", columnDefinition = "TEXT")
	private String errorMessage;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	public UUID getDeliveryId() {
		return deliveryId;
	}

	public void setDeliveryId(UUID deliveryId) {
		this.deliveryId = deliveryId;
	}

	public CommunicatorEvent getEvent() {
		return event;
	}

	public void setEvent(CommunicatorEvent event) {
		this.event = event;
	}

	public CommunicatorSubscription getSubscription() {
		return subscription;
	}

	public void setSubscription(CommunicatorSubscription subscription) {
		this.subscription = subscription;
	}

	public String getStatus() {
		return status;
	}

	public void setStatus(String status) {
		this.status = status;
	}

	public Integer getAttemptCount() {
		return attemptCount;
	}

	public void setAttemptCount(Integer attemptCount) {
		this.attemptCount = attemptCount;
	}

	public Integer getMaxRetry() {
		return maxRetry;
	}

	public void setMaxRetry(Integer maxRetry) {
		this.maxRetry = maxRetry;
	}

	public Instant getNextRetryAt() {
		return nextRetryAt;
	}

	public void setNextRetryAt(Instant nextRetryAt) {
		this.nextRetryAt = nextRetryAt;
	}

	public Instant getLastAttemptedAt() {
		return lastAttemptedAt;
	}

	public void setLastAttemptedAt(Instant lastAttemptedAt) {
		this.lastAttemptedAt = lastAttemptedAt;
	}

	public Instant getProcessedAt() {
		return processedAt;
	}

	public void setProcessedAt(Instant processedAt) {
		this.processedAt = processedAt;
	}

	public String getErrorMessage() {
		return errorMessage;
	}

	public void setErrorMessage(String errorMessage) {
		this.errorMessage = errorMessage;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(Instant createdAt) {
		this.createdAt = createdAt;
	}

}