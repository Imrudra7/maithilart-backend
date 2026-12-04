package in.maithilart.notification.entity.template;

import jakarta.persistence.*;

import java.util.UUID;

@Entity
@Table(name = "email_template", schema = "notification")
public class EmailTemplate {

    @Id
    @Column(name = "template_id", nullable = false)
    private UUID templateId;

    @Column(name = "subject", nullable = false, length = 255)
    private String subject;

    
    @Column(name = "html_body", nullable = false, columnDefinition = "TEXT")
    private String htmlBody;


    @Column(name = "text_body", columnDefinition = "TEXT")
    private String textBody;

    public EmailTemplate() {
    }

    public UUID getTemplateId() {
        return templateId;
    }

    public void setTemplateId(UUID templateId) {
        this.templateId = templateId;
    }

    public String getSubject() {
        return subject;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public String getHtmlBody() {
        return htmlBody;
    }

    public void setHtmlBody(String htmlBody) {
        this.htmlBody = htmlBody;
    }

    public String getTextBody() {
        return textBody;
    }

    public void setTextBody(String textBody) {
        this.textBody = textBody;
    }
}