package in.maithilart.user.dto;

import java.util.Map;

public class UserActivityTrackRequest {

    private String eventType;
    private String target;
    private Map<String, Object> metadata;

    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public String getTarget() { return target; }
    public void setTarget(String target) { this.target = target; }
    public Map<String, Object> getMetadata() { return metadata; }
    public void setMetadata(Map<String, Object> metadata) { this.metadata = metadata; }
}
