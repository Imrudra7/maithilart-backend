package in.maithilart.notification.entity.template;

import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "notification_template", schema = "notification")
public class NotificationTemplate {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@Column(name = "template_id")
	private UUID templateId;

	@Column(name = "template_key", nullable = false, length = 100)
	private String templateKey;

	@Column(name = "channel", nullable = false, length = 30)
	private String channel;

	@Column(name = "version", nullable = false)
	private Integer version;

	@Column(name = "active", nullable = false)
	private Boolean active;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at")
	private Instant updatedAt;

	public NotificationTemplate() {
	}

	public UUID getId() {
		return templateId;
	}

	public String getTemplateKey() {
		return templateKey;
	}

	public void setTemplateKey(String templateKey) {
		this.templateKey = templateKey;
	}

	public String getChannel() {
		return channel;
	}

	public void setChannel(String channel) {
		this.channel = channel;
	}

	
	public Integer getVersion() {
		return version;
	}

	public void setVersion(Integer version) {
		this.version = version;
	}

	public Boolean getActive() {
		return active;
	}

	public void setActive(Boolean active) {
		this.active = active;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	// getters and setters

}