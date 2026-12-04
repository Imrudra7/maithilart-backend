package in.maithilart.maithileventbus.dto;

import jakarta.validation.constraints.NotBlank;

public class SubscriptionUpsertRequest {

    @NotBlank(message = "subscriberName is required")
    private String subscriberName;

    @NotBlank(message = "eventType is required")
    private String eventType;

    private Boolean active = Boolean.TRUE;

    public String getSubscriberName() {
        return subscriberName;
    }

    public void setSubscriberName(String subscriberName) {
        this.subscriberName = subscriberName;
    }

    public String getEventType() {
        return eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public Boolean getActive() {
        return active;
    }

    public void setActive(Boolean active) {
        this.active = active;
    }
}
