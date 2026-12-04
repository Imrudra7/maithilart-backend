package in.maithilart.notification.entity;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "notification_recipient", schema = "notification")
public class NotificationRecipient {

	@Id
	@Column(name = "recipient_id")
	private UUID recipientId;

	@Column(name = "notification_id", nullable = false)
	private UUID notificationId;

	@Column(name = "recipient", nullable = false, length = 512)
	private String recipient;

	@Column(name = "recipient_type", nullable = false, length = 20)
	private String recipientType;

	@Column(name = "recipient_status", nullable = false, length = 30)
	private String recipientStatus;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at")
	private Instant updatedAt;
	// getters & setters

	public UUID getRecipientIdId() {
		return recipientId;
	}

	public void setRecipientIdId(UUID recipientId) {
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

	public Instant getUpdatedAt() {
		return updatedAt;
	}

}