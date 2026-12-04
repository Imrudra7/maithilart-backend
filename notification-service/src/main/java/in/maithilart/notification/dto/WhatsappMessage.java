package in.maithilart.notification.dto;

public class WhatsappMessage {

    private String to;
    private String providerTemplateName;
    private String languageCode;
    private String renderedBody;

    public String getTo() {
        return to;
    }

    public void setTo(String to) {
        this.to = to;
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
}
