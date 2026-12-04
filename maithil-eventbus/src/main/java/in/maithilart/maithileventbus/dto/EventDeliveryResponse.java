package in.maithilart.maithileventbus.dto;

import java.time.Instant;
import java.util.UUID;

public class EventDeliveryResponse {
	private UUID deliveryId;
	private UUID eventId;
	private UUID subscriptionId;
	private String subscriberName;
	private String status;
	private Integer attemptCount;
	private Integer maxRetry;
	private Instant nextRetryAt;
	private Instant lastAttemptedAt;
	private Instant processedAt;
	private String errorMessage;
	private Instant createdAt;

	public UUID getDeliveryId() { return deliveryId; }
	public void setDeliveryId(UUID deliveryId) { this.deliveryId = deliveryId; }
	public UUID getEventId() { return eventId; }
	public void setEventId(UUID eventId) { this.eventId = eventId; }
	public UUID getSubscriptionId() { return subscriptionId; }
	public void setSubscriptionId(UUID subscriptionId) { this.subscriptionId = subscriptionId; }
	public String getSubscriberName() { return subscriberName; }
	public void setSubscriberName(String subscriberName) { this.subscriberName = subscriberName; }
	public String getStatus() { return status; }
	public void setStatus(String status) { this.status = status; }
	public Integer getAttemptCount() { return attemptCount; }
	public void setAttemptCount(Integer attemptCount) { this.attemptCount = attemptCount; }
	public Integer getMaxRetry() { return maxRetry; }
	public void setMaxRetry(Integer maxRetry) { this.maxRetry = maxRetry; }
	public Instant getNextRetryAt() { return nextRetryAt; }
	public void setNextRetryAt(Instant nextRetryAt) { this.nextRetryAt = nextRetryAt; }
	public Instant getLastAttemptedAt() { return lastAttemptedAt; }
	public void setLastAttemptedAt(Instant lastAttemptedAt) { this.lastAttemptedAt = lastAttemptedAt; }
	public Instant getProcessedAt() { return processedAt; }
	public void setProcessedAt(Instant processedAt) { this.processedAt = processedAt; }
	public String getErrorMessage() { return errorMessage; }
	public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
	public Instant getCreatedAt() { return createdAt; }
	public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
