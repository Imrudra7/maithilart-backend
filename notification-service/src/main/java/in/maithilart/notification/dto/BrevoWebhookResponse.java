package in.maithilart.notification.dto;

import java.util.UUID;

public class BrevoWebhookResponse {

	private String event;
	private String messageId;
	private String email;
	private String action;
	private String deliveryStatus;
	private String notificationStatus;
	private UUID deliveryId;
	private UUID notificationId;

	public String getEvent() {
		return event;
	}

	public void setEvent(String event) {
		this.event = event;
	}

	public String getMessageId() {
		return messageId;
	}

	public void setMessageId(String messageId) {
		this.messageId = messageId;
	}

	public String getEmail() {
		return email;
	}

	public void setEmail(String email) {
		this.email = email;
	}

	public String getAction() {
		return action;
	}

	public void setAction(String action) {
		this.action = action;
	}

	public String getDeliveryStatus() {
		return deliveryStatus;
	}

	public void setDeliveryStatus(String deliveryStatus) {
		this.deliveryStatus = deliveryStatus;
	}

	public String getNotificationStatus() {
		return notificationStatus;
	}

	public void setNotificationStatus(String notificationStatus) {
		this.notificationStatus = notificationStatus;
	}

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
}
