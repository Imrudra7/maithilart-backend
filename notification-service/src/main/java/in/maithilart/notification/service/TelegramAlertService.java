package in.maithilart.notification.service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.ObjectMapper;

import in.maithilart.notification.entity.Notification;

@Service
public class TelegramAlertService {

    private static final Logger log = LoggerFactory.getLogger(TelegramAlertService.class);

    private final boolean enabled;
    private final String botToken;
    private final String chatId;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final Set<String> recentNotificationIds = ConcurrentHashMap.newKeySet();

    public TelegramAlertService(
            @Value("${maithil.telegram.enabled:false}") boolean enabled,
            @Value("${maithil.telegram.bot-token:}") String botToken,
            @Value("${maithil.telegram.chat-id:}") String chatId,
            ObjectMapper objectMapper) {
        this.enabled = enabled;
        this.botToken = botToken;
        this.chatId = chatId;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();
    }

    public void notifyIfImportant(Notification notification) {
        if (!enabled || botToken == null || botToken.isBlank() || chatId == null || chatId.isBlank()) {
            return;
        }
        if (notification == null) {
            return;
        }

        String priority = notification.getPriority() != null ? notification.getPriority().toUpperCase() : "";
        String channel = notification.getChannel() != null ? notification.getChannel().toUpperCase() : "";
        boolean isImportant = "HIGH".equals(priority) || "PUSH".equals(channel) || "EMAIL".equals(channel);

        if (!isImportant) {
            return;
        }

        String dedupKey = notification.getNotificationId() + ":" + channel;
        if (!recentNotificationIds.add(dedupKey)) {
            return;
        }
        if (recentNotificationIds.size() > 500) {
            recentNotificationIds.clear();
        }

        String text = String.format(
                "🔔 MaithilArt Alert\nChannel: %s\nPriority: %s\nID: %s",
                channel.isEmpty() ? "NOTIFICATION" : channel,
                priority.isEmpty() ? "NORMAL" : priority,
                notification.getNotificationId());

        sendAsync(text);
    }

    public void sendAsync(String text) {
        if (!enabled || botToken == null || botToken.isBlank() || chatId == null || chatId.isBlank()) {
            return;
        }
        try {
            String url = "https://api.telegram.org/bot" + botToken.trim() + "/sendMessage";
            String body = objectMapper.writeValueAsString(Map.of(
                    "chat_id", chatId.trim(),
                    "text", text));
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(5))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            httpClient.sendAsync(req, HttpResponse.BodyHandlers.discarding())
                    .exceptionally(ex -> {
                        log.debug("Telegram alert failed: {}", ex.getMessage());
                        return null;
                    });
        } catch (Exception ex) {
            log.debug("Telegram alert error: {}", ex.getMessage());
        }
    }
}
