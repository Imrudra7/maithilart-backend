package in.maithilart.notification.provider.email.brevo.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_EMPTY)
public class BrevoEmailRequest {

    private BrevoContact sender;

    private List<BrevoContact> to;

    private List<BrevoContact> cc;

    private List<BrevoContact> bcc;

    private String subject;

    private String htmlContent;

    private String textContent;

    public BrevoContact getSender() {
        return sender;
    }

    public void setSender(BrevoContact sender) {
        this.sender = sender;
    }

    public List<BrevoContact> getTo() {
        return to;
    }

    public void setTo(List<BrevoContact> to) {
        this.to = to;
    }

    public List<BrevoContact> getCc() {
        return cc;
    }

    public void setCc(List<BrevoContact> cc) {
        this.cc = cc;
    }

    public List<BrevoContact> getBcc() {
        return bcc;
    }

    public void setBcc(List<BrevoContact> bcc) {
        this.bcc = bcc;
    }

    public String getSubject() {
        return subject;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public String getHtmlContent() {
        return htmlContent;
    }

    public void setHtmlContent(String htmlContent) {
        this.htmlContent = htmlContent;
    }

    public String getTextContent() {
        return textContent;
    }

    public void setTextContent(String textContent) {
        this.textContent = textContent;
    }
}