package in.maithilart.notification.dto;

import java.time.Instant;
import java.util.UUID;

public class NotificationDeliveryAdminResponse {

	private UUID deliveryId;
	private UUID notificationId;
	private String providerSuccessMessageId;
	private String status;
	private Integer attemptCount;
	private Integer maxRetry;
	private Instant nextRetryAt;
	private Instant lastAttemptedAt;
	private Instant processedAt;
	private String errorMessage;
	private Instant createdAt;
	private String lastWebhookEvent;
	private Instant deliveredAt;
	private Instant openedAt;
	private Integer openCount;
	private Instant clickedAt;
	private Integer clickCount;

	public UUID getDeliveryId() {
		return deliveryId;
	}

	public void setDeliveryId(UUID deliveryId) {
		this.deliveryId = deliveryId;
	}

	public UUID getNotificationId() {
		return notificationId;
	}

	public void setNotificationId(UUID notificationId) {
		this.notificationId = notificationId;
	}

	public String getProviderSuccessMessageId() {
		return providerSuccessMessageId;
	}

	public void setProviderSuccessMessageId(String providerSuccessMessageId) {
		this.providerSuccessMessageId = providerSuccessMessageId;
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

	public String getLastWebhookEvent() {
		return lastWebhookEvent;
	}

	public void setLastWebhookEvent(String lastWebhookEvent) {
		this.lastWebhookEvent = lastWebhookEvent;
	}

	public Instant getDeliveredAt() {
		return deliveredAt;
	}

	public void setDeliveredAt(Instant deliveredAt) {
		this.deliveredAt = deliveredAt;
	}

	public Instant getOpenedAt() {
		return openedAt;
	}

	public void setOpenedAt(Instant openedAt) {
		this.openedAt = openedAt;
	}

	public Integer getOpenCount() {
		return openCount;
	}

	public void setOpenCount(Integer openCount) {
		this.openCount = openCount;
	}

	public Instant getClickedAt() {
		return clickedAt;
	}

	public void setClickedAt(Instant clickedAt) {
		this.clickedAt = clickedAt;
	}

	public Integer getClickCount() {
		return clickCount;
	}

	public void setClickCount(Integer clickCount) {
		this.clickCount = clickCount;
	}

	public void setCreatedAt(Instant createdAt) {
		this.createdAt = createdAt;
	}
}
