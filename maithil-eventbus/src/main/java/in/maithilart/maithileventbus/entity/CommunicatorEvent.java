package in.maithilart.maithileventbus.entity;

import java.time.Instant;
import java.util.UUID;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import io.hypersistence.utils.hibernate.type.json.JsonType;
import org.hibernate.annotations.Type;

@Entity
@Table(name = "event", schema = "communicator")
public class CommunicatorEvent {
	@Id
	@Column(name = "event_id", nullable = false, updatable = false)
	private UUID eventId;
	@Column(name = "event_type", nullable = false, length = 100)
	private String eventType;
	@Column(name = "entity_type", length = 100)
	private String entityType;
	@Column(name = "entity_id", length = 100)
	private String entityId;

	@Type(JsonType.class)
	@Column(name = "payload", nullable = false, columnDefinition = "jsonb")
	private String payload;
	@Type(JsonType.class)
	@Column(name = "metadata", columnDefinition = "jsonb")
	private String metadata;
	@Column(name = "payload_version", nullable = false)
	private Integer payloadVersion;
	@Column(name = "idempotency_key", unique = true, length = 150)
	private String idempotencyKey;
	@Column(name = "publisher", nullable = false, length = 100)
	private String publisher;
	@Column(name = "correlation_id")
	private UUID correlationId;
	@Column(name = "status", nullable = false, length = 30)
	private String status;
	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	public UUID getEventId() {
		return eventId;
	}

	public void setEventId(UUID eventId) {
		this.eventId = eventId;
	}

	public String getEventType() {
		return eventType;
	}

	public void setEventType(String eventType) {
		this.eventType = eventType;
	}

	public String getEntityType() {
		return entityType;
	}

	public void setEntityType(String entityType) {
		this.entityType = entityType;
	}

	public String getEntityId() {
		return entityId;
	}

	public void setEntityId(String entityId) {
		this.entityId = entityId;
	}

	public String getPayload() {
		return payload;
	}

	public void setPayload(String payload) {
		this.payload = payload;
	}

	public String getMetadata() {
		return metadata;
	}

	public void setMetadata(String metadata) {
		this.metadata = metadata;
	}

	public Integer getPayloadVersion() {
		return payloadVersion;
	}

	public void setPayloadVersion(Integer payloadVersion) {
		this.payloadVersion = payloadVersion;
	}

	public String getIdempotencyKey() {
		return idempotencyKey;
	}

	public void setIdempotencyKey(String idempotencyKey) {
		this.idempotencyKey = idempotencyKey;
	}

	public String getPublisher() {
		return publisher;
	}

	public void setPublisher(String sourceService) {
		this.publisher = sourceService;
	}

	public UUID getCorrelationId() {
		return correlationId;
	}

	public void setCorrelationId(UUID correlationId) {
		this.correlationId = correlationId;
	}

	public String getStatus() {
		return status;
	}

	public void setStatus(String status) {
		this.status = status;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(Instant createdAt) {
		this.createdAt = createdAt;
	}
}
