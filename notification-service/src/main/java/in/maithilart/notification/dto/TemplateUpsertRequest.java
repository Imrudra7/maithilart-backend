package in.maithilart.notification.dto;

import jakarta.validation.constraints.NotBlank;

public class TemplateUpsertRequest {

    @NotBlank(message = "templateKey is required")
    private String templateKey;

    @NotBlank(message = "channel is required")
    private String channel;

    private Boolean active = Boolean.TRUE;

    // EMAIL fields
    private String subject;
    private String htmlBody;
    private String textBody;

    // SMS fields
    private String message;

    // WHATSAPP fields
    private String providerTemplateName;
    private String languageCode;
    private String bodyTemplate;

    // PUSH fields
    private String title;
    private String body;
    private String imageUrl;
    private String deepLink;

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

    public Boolean getActive() {
        return active;
    }

    public void setActive(Boolean active) {
        this.active = active;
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

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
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

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getBody() {
        return body;
    }

    public void setBody(String body) {
        this.body = body;
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public void setImageUrl(String imageUrl) {
        this.imageUrl = imageUrl;
    }

    public String getDeepLink() {
        return deepLink;
    }

    public void setDeepLink(String deepLink) {
        this.deepLink = deepLink;
    }
}
