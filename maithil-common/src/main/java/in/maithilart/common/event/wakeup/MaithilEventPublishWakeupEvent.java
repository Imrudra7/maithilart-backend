package in.maithilart.common.event.wakeup;

import org.springframework.context.ApplicationEvent;

public class MaithilEventPublishWakeupEvent extends ApplicationEvent {
    private final String eventType;

    public MaithilEventPublishWakeupEvent(Object source, String eventType) {
        super(source);
        this.eventType = eventType;
    }

    public String getEventType() {
        return eventType;
    }
}
