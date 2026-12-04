package in.maithilart.notification.provider.sms;

import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import in.maithilart.notification.dto.EmailProviderResult;
import in.maithilart.notification.dto.SmsMessage;

@Service
public class GatewaySmsProvider implements SmsProvider {

    private static final Logger log = LoggerFactory.getLogger(GatewaySmsProvider.class);

    private final RestClient restClient;
    private final String mode;
    private final String webhookUrl;
    private final String webhookToken;

    public GatewaySmsProvider(
            RestClient restClient,
            @Value("${notification.sms.provider:log}") String mode,
            @Value("${notification.sms.webhook.url:}") String webhookUrl,
            @Value("${notification.sms.webhook.token:}") String webhookToken) {
        this.restClient = restClient;
        this.mode = mode;
        this.webhookUrl = webhookUrl;
        this.webhookToken = webhookToken;
    }

    @Override
    public EmailProviderResult send(SmsMessage message) {
        if ("webhook".equalsIgnoreCase(mode) && StringUtils.hasText(webhookUrl)) {
            restClient.post()
                    .uri(webhookUrl)
                    .header("Authorization", "Bearer " + webhookToken)
                    .header("Content-Type", "application/json")
                    .body(Map.of("to", message.getTo(), "message", message.getMessage()))
                    .retrieve()
                    .toBodilessEntity();

            String msgId = "sms-gw-" + UUID.randomUUID();
            log.info("[SMS][WEBHOOK] Sent to={} msgId={}", message.getTo(), msgId);
            return new EmailProviderResult(msgId);
        }

        String simId = "sms-sim-" + UUID.randomUUID().toString().substring(0, 8);
        log.info("[SMS][{}] to={} message={}", mode.toUpperCase(), message.getTo(), message.getMessage());
        return new EmailProviderResult(simId);
    }
}
