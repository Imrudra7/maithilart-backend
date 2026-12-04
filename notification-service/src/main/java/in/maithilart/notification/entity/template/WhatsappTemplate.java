package in.maithilart.notification.entity.template;

import jakarta.persistence.*;

import java.util.UUID;

@Entity
@Table(name = "whatsapp_template", schema = "notification")
public class WhatsappTemplate {

    @Id
    @Column(name = "template_id", nullable = false)
    private UUID templateId;

    @Column(name = "provider_template_name", nullable = false, length = 255)
    private String providerTemplateName;

    @Column(name = "language_code", nullable = false, length = 20)
    private String languageCode;

    @Column(name = "body_template", columnDefinition = "TEXT")
    private String bodyTemplate;

    public WhatsappTemplate() {
    }

    public UUID getTemplateId() {
        return templateId;
    }

    public void setTemplateId(UUID templateId) {
        this.templateId = templateId;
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

    public String getBodyTemplate() {
        return bodyTemplate;
    }

    public void setBodyTemplate(String bodyTemplate) {
        this.bodyTemplate = bodyTemplate;
    }
}
