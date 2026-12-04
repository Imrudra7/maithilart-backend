package in.maithilart.notification.entity.template;

import jakarta.persistence.*;

import java.util.UUID;

@Entity
@Table(name = "sms_template", schema = "notification")
public class SmsTemplate {

    @Id
    @Column(name = "template_id", nullable = false)
    private UUID templateId;

    @Column(name = "message", nullable = false, length = 1600)
    private String message;

    public SmsTemplate() {
    }

    public UUID getTemplateId() {
        return templateId;
    }

    public void setTemplateId(UUID templateId) {
        this.templateId = templateId;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}