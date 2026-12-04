package in.maithilart.payment.entity;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(
    name = "payment_webhook_log",
    schema = "payment",
    uniqueConstraints = {
        @UniqueConstraint(columnNames = "providerEventId")
    }
)
public class PaymentWebhookLog {

    @Id
    private UUID id;

    @Column(nullable = false)
    private String provider;

    @Column(nullable = false)
    private String eventType;

    @Column(nullable = false)
    private String providerEventId;

    @Lob
    @Column(nullable = false)
    private String payload;

    @Column(nullable = false)
    private Boolean processed;

    @CreationTimestamp
    private Instant receivedAt;

	public UUID getId() {
		return id;
	}

	public void setId(UUID id) {
		this.id = id;
	}

	public String getProvider() {
		return provider;
	}

	public void setProvider(String provider) {
		this.provider = provider;
	}

	public String getEventType() {
		return eventType;
	}

	public void setEventType(String eventType) {
		this.eventType = eventType;
	}

	public String getProviderEventId() {
		return providerEventId;
	}

	public void setProviderEventId(String providerEventId) {
		this.providerEventId = providerEventId;
	}

	public String getPayload() {
		return payload;
	}

	public void setPayload(String payload) {
		this.payload = payload;
	}

	public Boolean getProcessed() {
		return processed;
	}

	public void setProcessed(Boolean processed) {
		this.processed = processed;
	}

	public Instant getReceivedAt() {
		return receivedAt;
	}
    
}
