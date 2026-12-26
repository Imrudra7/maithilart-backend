package in.maithilart.auth.service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class TurnstileService {

    private static final Logger log = LoggerFactory.getLogger(TurnstileService.class);
    private static final String VERIFY_URL = "https://challenges.cloudflare.com/turnstile/v0/siteverify";

    private final boolean enabled;
    private final String secretKey;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public TurnstileService(
            @Value("${maithil.turnstile.enabled:false}") boolean enabled,
            @Value("${maithil.turnstile.secret-key:}") String secretKey,
            ObjectMapper objectMapper) {
        this.enabled = enabled;
        this.secretKey = secretKey;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();
    }

    public boolean verify(String token, String remoteIp) {
        if (!enabled || secretKey == null || secretKey.isBlank()) {
            return true;
        }
        if (token == null || token.isBlank()) {
            return false;
        }
        try {
            StringBuilder form = new StringBuilder();
            form.append("secret=").append(URLEncoder.encode(secretKey.trim(), StandardCharsets.UTF_8));
            form.append("&response=").append(URLEncoder.encode(token.trim(), StandardCharsets.UTF_8));
            if (remoteIp != null && !remoteIp.isBlank()) {
                form.append("&remoteip=").append(URLEncoder.encode(remoteIp.trim(), StandardCharsets.UTF_8));
            }

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(VERIFY_URL))
                    .timeout(Duration.ofSeconds(5))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form.toString()))
                    .build();

            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300 && resp.body() != null) {
                JsonNode node = objectMapper.readTree(resp.body());
                return node.path("success").asBoolean(false);
            }
        } catch (Exception ex) {
            log.warn("Turnstile verification error: {}", ex.getMessage());
        }
        return false;
    }
}
