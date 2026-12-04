package in.maithilart.notification.provider.whatsapp;

import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import in.maithilart.notification.dto.EmailProviderResult;
import in.maithilart.notification.dto.WhatsappMessage;

@Service
public class MetaWhatsappProvider implements WhatsappProvider {

    private static final Logger log = LoggerFactory.getLogger(MetaWhatsappProvider.class);

    private final RestClient restClient;
    private final String mode;
    private final String apiUrl;
    private final String phoneNumberId;
    private final String accessToken;

    public MetaWhatsappProvider(
            RestClient restClient,
            @Value("${notification.whatsapp.provider:log}") String mode,
            @Value("${notification.whatsapp.meta.url:}") String apiUrl,
            @Value("${notification.whatsapp.meta.phone-number-id:}") String phoneNumberId,
            @Value("${notification.whatsapp.meta.token:}") String accessToken) {
        this.restClient = restClient;
        this.mode = mode;
        this.apiUrl = apiUrl;
        this.phoneNumberId = phoneNumberId;
        this.accessToken = accessToken;
    }

    @Override
    public EmailProviderResult send(WhatsappMessage message) {
        if ("meta".equalsIgnoreCase(mode) && StringUtils.hasText(apiUrl) && StringUtils.hasText(accessToken)) {
            String endpoint = apiUrl.endsWith("/")
                    ? apiUrl + phoneNumberId + "/messages"
                    : apiUrl + "/" + phoneNumberId + "/messages";

            Map<String, Object> body = Map.of(
                    "messaging_product", "whatsapp",
                    "to", message.getTo().replace("+", ""),
                    "type", "text",
                    "text", Map.of("body", message.getRenderedBody() != null ? message.getRenderedBody() : "")
            );

            restClient.post()
                    .uri(endpoint)
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Content-Type", "application/json")
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();

            String msgId = "wa-meta-" + UUID.randomUUID();
            log.info("[WHATSAPP][META] Sent template={} to={} msgId={}",
                    message.getProviderTemplateName(), message.getTo(), msgId);
            return new EmailProviderResult(msgId);
        }

        String simId = "wa-sim-" + UUID.randomUUID().toString().substring(0, 8);
        log.info("[WHATSAPP][{}] to={} template={} ({}) body={}",
                mode.toUpperCase(), message.getTo(), message.getProviderTemplateName(),
                message.getLanguageCode(), message.getRenderedBody());
        return new EmailProviderResult(simId);
    }
}
