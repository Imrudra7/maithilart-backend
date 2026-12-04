package in.maithilart.maithileventbus.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public class EventResponse {
	private UUID eventId;
	private String eventType;
	private String entityType;
	private String entityId;
	private String payload;
	private String metadata;
	private Integer payloadVersion;
	private String idempotencyKey;
	private String publisher;
	private UUID correlationId;
	private String status;
	private Instant createdAt;
	private List<EventDeliveryResponse> deliveries;

	public UUID getEventId() { return eventId; }
	public void setEventId(UUID eventId) { this.eventId = eventId; }
	public String getEventType() { return eventType; }
	public void setEventType(String eventType) { this.eventType = eventType; }
	public String getEntityType() { return entityType; }
	public void setEntityType(String entityType) { this.entityType = entityType; }
	public String getEntityId() { return entityId; }
	public void setEntityId(String entityId) { this.entityId = entityId; }
	public String getPayload() { return payload; }
	public void setPayload(String payload) { this.payload = payload; }
	public String getMetadata() { return metadata; }
	public void setMetadata(String metadata) { this.metadata = metadata; }
	public Integer getPayloadVersion() { return payloadVersion; }
	public void setPayloadVersion(Integer payloadVersion) { this.payloadVersion = payloadVersion; }
	public String getIdempotencyKey() { return idempotencyKey; }
	public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
	public String getPublisher() { return publisher; }
	public void setPublisher(String publisher) { this.publisher = publisher; }
	public UUID getCorrelationId() { return correlationId; }
	public void setCorrelationId(UUID correlationId) { this.correlationId = correlationId; }
	public String getStatus() { return status; }
	public void setStatus(String status) { this.status = status; }
	public Instant getCreatedAt() { return createdAt; }
	public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
	public List<EventDeliveryResponse> getDeliveries() { return deliveries; }
	public void setDeliveries(List<EventDeliveryResponse> deliveries) { this.deliveries = deliveries; }
}
