package in.maithilart.notification.service;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * Renders {@code {{key}}}, nested dot paths {@code {{address.city}}}, and optional
 * fallback defaults {@code {{fullName|Collector}}} cleanly without leaving raw
 * placeholders or literal "null" strings.
 */
@Component
public class TemplateRenderEngine {

    private static final Pattern TOKEN_PATTERN =
            Pattern.compile("\\{\\{\\s*([a-zA-Z0-9_.\\-]+)(?:\\|([^}]*))?\\s*\\}\\}");

    public String render(String template, Map<String, Object> context) {
        if (template == null) {
            return null;
        }
        if (context == null || context.isEmpty()) {
            return stripEmptyDefaults(template);
        }

        Matcher matcher = TOKEN_PATTERN.matcher(template);
        StringBuilder out = new StringBuilder();

        while (matcher.find()) {
            String path = matcher.group(1);
            String fallback = matcher.group(2) != null ? matcher.group(2) : "";
            Object resolved = resolvePath(context, path);

            String replacement;
            if (resolved == null) {
                replacement = fallback;
            } else {
                String text = String.valueOf(resolved).trim();
                replacement = (text.isEmpty() || "null".equalsIgnoreCase(text)) ? fallback : text;
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    public Object resolvePath(Map<String, Object> context, String path) {
        if (context == null || path == null || path.isBlank()) {
            return null;
        }
        if (context.containsKey(path)) {
            return context.get(path);
        }
        String[] parts = path.split("\\.");
        Object current = context;
        for (String part : parts) {
            if (current instanceof Map<?, ?> map) {
                current = map.get(part);
            } else {
                return null;
            }
        }
        return current;
    }

    public String resolveRecipientEmail(Map<String, Object> payload) {
        List<String> keys = List.of("email", "recipientEmail", "userEmail", "customerEmail", "recipient", "to");
        String email = firstValidEmail(payload, keys);
        if (email != null) return email;

        for (String nested : List.of("user", "customer", "metadata", "data", "payload")) {
            Object obj = payload.get(nested);
            if (obj instanceof Map<?, ?> map) {
                email = firstValidEmail(map, keys);
                if (email != null) return email;
            }
        }
        return null;
    }

    public String resolveRecipientPhone(Map<String, Object> payload) {
        List<String> keys = List.of("phoneNumber", "whatsappNumber", "mobile", "phone", "recipientPhone");
        String phone = firstValidPhone(payload, keys);
        if (phone != null) return phone;

        for (String nested : List.of("address", "user", "customer", "metadata", "data", "payload")) {
            Object obj = payload.get(nested);
            if (obj instanceof Map<?, ?> map) {
                phone = firstValidPhone(map, keys);
                if (phone != null) return phone;
            }
        }
        return null;
    }

    public String resolvePushTarget(Map<String, Object> payload) {
        for (String key : List.of("deviceToken", "fcmToken", "userId", "email", "customerId")) {
            Object v = payload.get(key);
            if (v != null) {
                String str = String.valueOf(v).trim();
                if (!str.isEmpty() && !"null".equalsIgnoreCase(str)) {
                    return str;
                }
            }
        }
        return null;
    }

    public String normalizePhone(Object raw) {
        if (raw == null) return null;
        String str = String.valueOf(raw).trim();
        if (str.isEmpty() || "null".equalsIgnoreCase(str)) return null;

        String digits = str.replaceAll("\\D", "");
        if (digits.length() == 10 && digits.matches("^[6-9]\\d{9}$")) {
            return "+91" + digits;
        }
        if (digits.length() == 12 && digits.startsWith("91")) {
            return "+" + digits;
        }
        if (digits.length() == 11 && digits.startsWith("0")) {
            return "+91" + digits.substring(1);
        }
        if (digits.length() >= 8 && digits.length() <= 15) {
            return "+" + digits;
        }
        return null;
    }

    private String firstValidEmail(Map<?, ?> source, List<String> keys) {
        for (String key : keys) {
            String normalized = normalizeEmail(source.get(key));
            if (normalized != null) return normalized;
        }
        return null;
    }

    private String firstValidPhone(Map<?, ?> source, List<String> keys) {
        for (String key : keys) {
            String normalized = normalizePhone(source.get(key));
            if (normalized != null) return normalized;
        }
        return null;
    }

    private String normalizeEmail(Object value) {
        if (value == null) return null;
        if (value instanceof Iterable<?> values) {
            for (Object item : values) {
                String email = normalizeEmail(item);
                if (email != null) return email;
            }
            return null;
        }
        String email = String.valueOf(value).trim();
        if (email.isBlank() || "null".equalsIgnoreCase(email) || !email.contains("@")) {
            return null;
        }
        return email;
    }

    private String stripEmptyDefaults(String template) {
        Matcher matcher = TOKEN_PATTERN.matcher(template);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String fallback = matcher.group(2) != null ? matcher.group(2) : "";
            matcher.appendReplacement(out, Matcher.quoteReplacement(fallback));
        }
        matcher.appendTail(out);
        return out.toString();
    }
}
