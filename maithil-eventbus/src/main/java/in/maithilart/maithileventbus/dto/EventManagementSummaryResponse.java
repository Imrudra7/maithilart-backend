package in.maithilart.maithileventbus.dto;

import java.util.List;

public class EventManagementSummaryResponse {
	private List<CountMetricResponse> eventStatus;
	private List<CountMetricResponse> deliveryStatus;
	private List<CountMetricResponse> eventTypeVolume;
	private List<CountMetricResponse> publisherVolume;
	private List<CountMetricResponse> subscriberDeadLetters;

	public List<CountMetricResponse> getEventStatus() {
		return eventStatus;
	}

	public void setEventStatus(List<CountMetricResponse> eventStatus) {
		this.eventStatus = eventStatus;
	}

	public List<CountMetricResponse> getDeliveryStatus() {
		return deliveryStatus;
	}

	public void setDeliveryStatus(List<CountMetricResponse> deliveryStatus) {
		this.deliveryStatus = deliveryStatus;
	}

	public List<CountMetricResponse> getEventTypeVolume() {
		return eventTypeVolume;
	}

	public void setEventTypeVolume(List<CountMetricResponse> eventTypeVolume) {
		this.eventTypeVolume = eventTypeVolume;
	}

	public List<CountMetricResponse> getPublisherVolume() {
		return publisherVolume;
	}

	public void setPublisherVolume(List<CountMetricResponse> publisherVolume) {
		this.publisherVolume = publisherVolume;
	}

	public List<CountMetricResponse> getSubscriberDeadLetters() {
		return subscriberDeadLetters;
	}

	public void setSubscriberDeadLetters(List<CountMetricResponse> subscriberDeadLetters) {
		this.subscriberDeadLetters = subscriberDeadLetters;
	}
}
