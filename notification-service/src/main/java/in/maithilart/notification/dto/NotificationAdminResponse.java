package in.maithilart.notification.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public class NotificationAdminResponse {

	private UUID notificationId;
	private UUID eventId;
	private String channel;
	private String notificationStatus;
	private String priority;
	private Instant scheduledAt;
	private Instant sentAt;
	private Instant createdAt;
	private Instant updatedAt;
	private String subject;
	private String htmlBody;
	private String textBody;
	private String senderEmail;
	private String senderName;
	private List<NotificationRecipientResponse> recipients;
	private List<NotificationDeliveryAdminResponse> deliveries;

	public UUID getNotificationId() {
		return notificationId;
	}

	public void setNotificationId(UUID notificationId) {
		this.notificationId = notificationId;
	}

	public UUID getEventId() {
		return eventId;
	}

	public void setEventId(UUID eventId) {
		this.eventId = eventId;
	}

	public String getChannel() {
		return channel;
	}

	public void setChannel(String channel) {
		this.channel = channel;
	}

	public String getNotificationStatus() {
		return notificationStatus;
	}

	public void setNotificationStatus(String notificationStatus) {
		this.notificationStatus = notificationStatus;
	}

	public String getPriority() {
		return priority;
	}

	public void setPriority(String priority) {
		this.priority = priority;
	}

	public Instant getScheduledAt() {
		return scheduledAt;
	}

	public void setScheduledAt(Instant scheduledAt) {
		this.scheduledAt = scheduledAt;
	}

	public Instant getSentAt() {
		return sentAt;
	}

	public void setSentAt(Instant sentAt) {
		this.sentAt = sentAt;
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

	public String getSubject() {
		return subject;
	}

	public void setSubject(String subject) {
		this.subject = subject;
	}

	public String getHtmlBody() {
		return htmlBody;
	}

	public void setHtmlBody(String htmlBody) {
		this.htmlBody = htmlBody;
	}

	public String getTextBody() {
		return textBody;
	}

	public void setTextBody(String textBody) {
		this.textBody = textBody;
	}

	public String getSenderEmail() {
		return senderEmail;
	}

	public void setSenderEmail(String senderEmail) {
		this.senderEmail = senderEmail;
	}

	public String getSenderName() {
		return senderName;
	}

	public void setSenderName(String senderName) {
		this.senderName = senderName;
	}

	public List<NotificationRecipientResponse> getRecipients() {
		return recipients;
	}

	public void setRecipients(List<NotificationRecipientResponse> recipients) {
		this.recipients = recipients;
	}

	public List<NotificationDeliveryAdminResponse> getDeliveries() {
		return deliveries;
	}

	public void setDeliveries(List<NotificationDeliveryAdminResponse> deliveries) {
		this.deliveries = deliveries;
	}
}
