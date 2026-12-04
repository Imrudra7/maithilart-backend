package in.maithilart.notification.provider.email.brevo;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import in.maithilart.notification.dto.EmailMessage;
import in.maithilart.notification.dto.EmailProviderResult;
import in.maithilart.notification.provider.email.EmailProvider;
import in.maithilart.notification.provider.email.brevo.dto.BrevoContact;
import in.maithilart.notification.provider.email.brevo.dto.BrevoEmailRequest;
import in.maithilart.notification.provider.email.brevo.dto.BrevoEmailResponse;

@Service
public class BrevoEmailProvider implements EmailProvider {
    private static final Logger log = LoggerFactory.getLogger(BrevoEmailProvider.class);

    private final RestClient restClient;
    
    private final String apiUrl;
    private final String apiKey;
    private final String senderEmail;
    private final String senderName;

    public BrevoEmailProvider(
            RestClient restClient,
            @Value("${brevo.api.url}") String apiUrl,
            @Value("${brevo.api.key}") String apiKey,
            @Value("${brevo.sender.email}") String senderEmail,
            @Value("${brevo.sender.name}") String senderName) {

        this.restClient = restClient;
        this.apiUrl = apiUrl;
        this.apiKey = apiKey;
        this.senderEmail = senderEmail;
        this.senderName = senderName;
    }

    @Override
    public EmailProviderResult send(EmailMessage email) throws Exception{

        BrevoEmailRequest request = buildRequest(email);
        BrevoEmailResponse response = restClient
                .post()
                .uri(apiUrl)
                .header("api-key", apiKey)
                .header("accept", "application/json")
                .header("content-type", "application/json")
                .body(request)
                .retrieve()
                .onStatus(
                        status -> status.isError(),
                        (req, res) -> {
                            log.error("Brevo email request failed with status={}", res.getStatusCode());
                        }
                )
                .body(BrevoEmailResponse.class);

        if (response == null || response.getMessageId() == null) {
            throw new IllegalStateException("Brevo accepted request but messageId was not returned");
        }

        log.info("Email submitted to Brevo messageId={}", response.getMessageId());
        
        return new EmailProviderResult(response.getMessageId());
    }

    private BrevoEmailRequest buildRequest(EmailMessage email) {

        BrevoEmailRequest request = new BrevoEmailRequest();

        request.setSender(
                new BrevoContact(senderName, senderEmail)
        );

        request.setTo(toContacts(email.getTo()));
        request.setCc(toContacts(email.getCc()));
        request.setBcc(toContacts(email.getBcc()));

        request.setSubject(email.getSubject());
        request.setHtmlContent(email.getHtmlBody());
        request.setTextContent(email.getTextBody());

        return request;
    }

    private List<BrevoContact> toContacts(List<String> emails) {

        if (emails == null || emails.isEmpty()) {
            return List.of();
        }

        return emails.stream().map(BrevoContact::new).toList();
    }

}
