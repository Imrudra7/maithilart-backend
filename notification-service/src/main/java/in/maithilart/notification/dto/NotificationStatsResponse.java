package in.maithilart.notification.dto;

import java.util.List;

public class NotificationStatsResponse {

	private long pendingNotifications;
	private long sentNotifications;
	private long failedNotifications;
	private long pendingDeliveries;
	private long successDeliveries;
	private long deadLetterDeliveries;
	private long activeTemplates;
	private long pausedTemplates;
	private List<CountMetricResponse> notificationStatus;
	private List<CountMetricResponse> deliveryStatus;
	private List<CountMetricResponse> channelVolume;

	public long getPendingNotifications() {
		return pendingNotifications;
	}

	public void setPendingNotifications(long pendingNotifications) {
		this.pendingNotifications = pendingNotifications;
	}

	public long getSentNotifications() {
		return sentNotifications;
	}

	public void setSentNotifications(long sentNotifications) {
		this.sentNotifications = sentNotifications;
	}

	public long getFailedNotifications() {
		return failedNotifications;
	}

	public void setFailedNotifications(long failedNotifications) {
		this.failedNotifications = failedNotifications;
	}

	public long getPendingDeliveries() {
		return pendingDeliveries;
	}

	public void setPendingDeliveries(long pendingDeliveries) {
		this.pendingDeliveries = pendingDeliveries;
	}

	public long getSuccessDeliveries() {
		return successDeliveries;
	}

	public void setSuccessDeliveries(long successDeliveries) {
		this.successDeliveries = successDeliveries;
	}

	public long getDeadLetterDeliveries() {
		return deadLetterDeliveries;
	}

	public void setDeadLetterDeliveries(long deadLetterDeliveries) {
		this.deadLetterDeliveries = deadLetterDeliveries;
	}

	public long getActiveTemplates() {
		return activeTemplates;
	}

	public void setActiveTemplates(long activeTemplates) {
		this.activeTemplates = activeTemplates;
	}

	public long getPausedTemplates() {
		return pausedTemplates;
	}

	public void setPausedTemplates(long pausedTemplates) {
		this.pausedTemplates = pausedTemplates;
	}

	public List<CountMetricResponse> getNotificationStatus() {
		return notificationStatus;
	}

	public void setNotificationStatus(List<CountMetricResponse> notificationStatus) {
		this.notificationStatus = notificationStatus;
	}

	public List<CountMetricResponse> getDeliveryStatus() {
		return deliveryStatus;
	}

	public void setDeliveryStatus(List<CountMetricResponse> deliveryStatus) {
		this.deliveryStatus = deliveryStatus;
	}

	public List<CountMetricResponse> getChannelVolume() {
		return channelVolume;
	}

	public void setChannelVolume(List<CountMetricResponse> channelVolume) {
		this.channelVolume = channelVolume;
	}
}
