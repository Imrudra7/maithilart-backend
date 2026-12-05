package in.maithilart.common.logging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.io.OutputStream;
import java.security.Principal;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Safely formats method input arguments and output payloads for logs,
 * masking secrets/PII, summarizing huge collections, and guarding against
 * framework streams or uninitialized lazy JPA proxies.
 */
public class LogPayloadFormatter {

    private final MaithilLoggingProperties properties;
    private final ObjectMapper mapper;

    public LogPayloadFormatter(MaithilLoggingProperties properties) {
        this.properties = properties;
        this.mapper = new ObjectMapper();
        this.mapper.registerModule(new JavaTimeModule());
        this.mapper.configure(SerializationFeature.FAIL_ON_EMPTY_BEANS, false);
        this.mapper.configure(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, false);
    }

    public String formatArgs(String[] paramNames, Object[] args) {
        if (args == null || args.length == 0) {
            return "()";
        }
        StringBuilder sb = new StringBuilder("(");
        for (int i = 0; i < args.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            String name = (paramNames != null && i < paramNames.length && paramNames[i] != null)
                    ? paramNames[i]
                    : "arg" + i;
            if (isSensitiveKey(name) && properties.isMaskSensitive()) {
                sb.append(name).append("=\"***\"");
            } else {
                sb.append(name).append("=").append(formatValue(args[i]));
            }
        }
        sb.append(")");
        return truncate(sb.toString(), properties.getMaxPayloadLength());
    }

    public String formatResult(Object result) {
        if (result == null) {
            return "null";
        }
        if (result instanceof ResponseEntity<?> responseEntity) {
            Object body = responseEntity.getBody();
            String bodyStr = body == null ? "empty" : formatValue(body);
            return truncate("ResponseEntity<" + responseEntity.getStatusCode().value() + "> " + bodyStr,
                    properties.getMaxPayloadLength());
        }
        return truncate(formatValue(result), properties.getMaxPayloadLength());
    }

    private String formatValue(Object value) {
        if (value == null) {
            return "null";
        }
        if (isNonSerializableFrameworkType(value)) {
            if (value instanceof MultipartFile file) {
                return "[File:" + file.getOriginalFilename() + " size=" + file.getSize() + "]";
            }
            return "[" + value.getClass().getSimpleName() + "]";
        }
        if (value instanceof CharSequence str) {
            return "\"" + truncate(str.toString(), Math.min(200, properties.getMaxPayloadLength())) + "\"";
        }
        if (value instanceof Number || value instanceof Boolean || value instanceof Enum<?>) {
            return String.valueOf(value);
        }
        if (value instanceof Collection<?> col) {
            int size = col.size();
            if (size > 8) {
                return col.getClass().getSimpleName() + "(size=" + size + ")";
            }
        }
        if (value instanceof Map<?, ?> map && map.size() > 15) {
            return "Map(size=" + map.size() + ")";
        }

        try {
            JsonNode tree = mapper.valueToTree(value);
            if (properties.isMaskSensitive() && tree != null) {
                maskNode(tree);
            }
            return mapper.writeValueAsString(tree);
        } catch (Exception ex) {
            // Fallback safely for Hibernate lazy proxies or circular references
            return value.getClass().getSimpleName() + "@" + Integer.toHexString(System.identityHashCode(value));
        }
    }

    private void maskNode(JsonNode node) {
        if (node instanceof ObjectNode obj) {
            Iterator<Map.Entry<String, JsonNode>> fields = obj.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                if (isSensitiveKey(entry.getKey())) {
                    entry.setValue(obj.textNode("***"));
                } else {
                    maskNode(entry.getValue());
                }
            }
        } else if (node instanceof ArrayNode arr) {
            for (JsonNode item : arr) {
                maskNode(item);
            }
        }
    }

    private boolean isSensitiveKey(String key) {
        if (key == null || !properties.isMaskSensitive()) {
            return false;
        }
        String lower = key.toLowerCase(Locale.ROOT);
        List<String> keys = properties.getMaskKeys();
        for (String k : keys) {
            if (k != null && !k.isBlank() && lower.contains(k.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private boolean isNonSerializableFrameworkType(Object obj) {
        String clsName = obj.getClass().getName();
        return obj instanceof InputStream
                || obj instanceof OutputStream
                || obj instanceof MultipartFile
                || obj instanceof Principal
                || obj instanceof Throwable
                || obj instanceof java.sql.Wrapper
                || obj instanceof java.sql.Connection
                || obj instanceof javax.sql.DataSource
                || obj instanceof java.sql.Statement
                || obj instanceof java.sql.ResultSet
                || clsName.startsWith("com.zaxxer.hikari.")
                || clsName.startsWith("org.postgresql.")
                || clsName.startsWith("jakarta.servlet.")
                || clsName.startsWith("org.springframework.validation.")
                || clsName.startsWith("org.springframework.web.multipart.")
                || clsName.startsWith("org.springframework.security.core.Authentication");
    }

    private String truncate(String text, int maxLen) {
        int safeMax = Math.max(80, maxLen);
        if (text == null || text.length() <= safeMax) {
            return text;
        }
        return text.substring(0, safeMax) + "...(truncated)";
    }
}
