package in.maithilart.notification.dto;

import java.time.Instant;
import java.util.UUID;

public class NotificationRecipientResponse {

	private UUID recipientId;
	private UUID notificationId;
	private String recipient;
	private String recipientType;
	private String recipientStatus;
	private Instant createdAt;
	private Instant updatedAt;

	public UUID getRecipientId() {
		return recipientId;
	}

	public void setRecipientId(UUID recipientId) {
		this.recipientId = recipientId;
	}

	public UUID getNotificationId() {
		return notificationId;
	}

	public void setNotificationId(UUID notificationId) {
		this.notificationId = notificationId;
	}

	public String getRecipient() {
		return recipient;
	}

	public void setRecipient(String recipient) {
		this.recipient = recipient;
	}

	public String getRecipientType() {
		return recipientType;
	}

	public void setRecipientType(String recipientType) {
		this.recipientType = recipientType;
	}

	public String getRecipientStatus() {
		return recipientStatus;
	}

	public void setRecipientStatus(String recipientStatus) {
		this.recipientStatus = recipientStatus;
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
}
