package in.maithilart.maithileventbus.config;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "maithil.subscriptions")
public class SubscriptionProperties {

	private Map<String, SubscriberConfig> subscribers = new HashMap<>();

	public Map<String, SubscriberConfig> getSubscribers() {
		return subscribers;
	}

	public void setSubscribers(Map<String, SubscriberConfig> subscribers) {
		this.subscribers = subscribers;
	}

	public static class SubscriberConfig {

		private Boolean active;

		private List<String> events;

		public Boolean getActive() {
			return active;
		}

		public void setActive(Boolean active) {
			this.active = active;
		}

		public List<String> getEvents() {
			return events;
		}

		public void setEvents(List<String> events) {
			this.events = events;
		}
	}
}