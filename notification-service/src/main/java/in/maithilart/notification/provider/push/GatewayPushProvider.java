package in.maithilart.notification.provider.push;

import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import in.maithilart.notification.dto.EmailProviderResult;
import in.maithilart.notification.dto.PushMessage;

@Service
public class GatewayPushProvider implements PushProvider {

    private static final Logger log = LoggerFactory.getLogger(GatewayPushProvider.class);

    private final RestClient restClient;
    private final String mode;
    private final String webhookUrl;
    private final String webhookToken;

    public GatewayPushProvider(
            RestClient restClient,
            @Value("${notification.push.provider:log}") String mode,
            @Value("${notification.push.webhook.url:}") String webhookUrl,
            @Value("${notification.push.webhook.token:}") String webhookToken) {
        this.restClient = restClient;
        this.mode = mode;
        this.webhookUrl = webhookUrl;
        this.webhookToken = webhookToken;
    }

    @Override
    public EmailProviderResult send(PushMessage message) {
        if ("webhook".equalsIgnoreCase(mode) && StringUtils.hasText(webhookUrl)) {
            restClient.post()
                    .uri(webhookUrl)
                    .header("Authorization", "Bearer " + webhookToken)
                    .header("Content-Type", "application/json")
                    .body(Map.of(
                            "target", message.getTarget(),
                            "title", message.getTitle(),
                            "body", message.getBody(),
                            "deepLink", message.getDeepLink() != null ? message.getDeepLink() : ""))
                    .retrieve()
                    .toBodilessEntity();

            String msgId = "push-gw-" + UUID.randomUUID();
            log.info("[PUSH][WEBHOOK] Sent target={} msgId={}", message.getTarget(), msgId);
            return new EmailProviderResult(msgId);
        }

        String simId = "push-sim-" + UUID.randomUUID().toString().substring(0, 8);
        log.info("[PUSH][{}] target={} title=\"{}\" body=\"{}\" link={}",
                mode.toUpperCase(), message.getTarget(), message.getTitle(), message.getBody(), message.getDeepLink());
        return new EmailProviderResult(simId);
    }
}
