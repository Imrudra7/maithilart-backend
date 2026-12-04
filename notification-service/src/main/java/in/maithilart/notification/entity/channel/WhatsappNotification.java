package in.maithilart.notification.entity.channel;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

@Entity
@Table(name = "whatsapp_notification", schema = "notification")
public class WhatsappNotification {

    @Id
    @Column(name = "notification_id", nullable = false)
    private UUID notificationId;

    @Column(name = "provider_template_name", length = 255)
    private String providerTemplateName;

    @Column(name = "language_code", length = 20)
    private String languageCode;

    @Lob
    @Column(name = "rendered_body")
    private String renderedBody;

    public WhatsappNotification() {
    }

	public UUID getNotificationId() {
		return notificationId;
	}

	public void setNotificationId(UUID notificationId) {
		this.notificationId = notificationId;
	}

	public String getProviderTemplateName() {
		return providerTemplateName;
	}

	public void setProviderTemplateName(String providerTemplateName) {
		this.providerTemplateName = providerTemplateName;
	}

	public String getLanguageCode() {
		return languageCode;
	}

	public void setLanguageCode(String languageCode) {
		this.languageCode = languageCode;
	}

	public String getRenderedBody() {
		return renderedBody;
	}

	public void setRenderedBody(String renderedBody) {
		this.renderedBody = renderedBody;
	} 

    // getters and setters
}
