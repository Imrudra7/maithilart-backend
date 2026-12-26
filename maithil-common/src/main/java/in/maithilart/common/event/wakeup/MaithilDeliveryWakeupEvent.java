package in.maithilart.common.event.wakeup;

import org.springframework.context.ApplicationEvent;

public class MaithilDeliveryWakeupEvent extends ApplicationEvent {
    private final String target;

    public MaithilDeliveryWakeupEvent(Object source, String target) {
        super(source);
        this.target = target;
    }

    public String getTarget() {
        return target;
    }
}
