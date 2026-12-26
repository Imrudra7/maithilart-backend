package in.maithilart.common.storage;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.xml.parsers.DocumentBuilderFactory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Shared Cloudflare R2 (S3-compatible) client available to every microservice via maithil-common.
 */
public class R2StorageService {

    private static final Logger log = LoggerFactory.getLogger(R2StorageService.class);
    private static final DateTimeFormatter AMZ_DATE = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'");
    private static final DateTimeFormatter DATE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final boolean enabled;
    private final String accountId;
    private final String accessKeyId;
    private final String secretAccessKey;
    private final String bucket;
    private final HttpClient httpClient;

    public R2StorageService(
            boolean enabled,
            String accountId,
            String accessKeyId,
            String secretAccessKey,
            String bucket) {
        this.enabled = enabled;
        this.accountId = accountId != null ? accountId.trim() : "";
        this.accessKeyId = accessKeyId != null ? accessKeyId.trim() : "";
        this.secretAccessKey = secretAccessKey != null ? secretAccessKey.trim() : "";
        this.bucket = bucket != null && !bucket.isBlank() ? bucket.trim() : "maithilart-backups";
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    public boolean isEnabled() {
        return enabled && !accountId.isBlank() && !accessKeyId.isBlank() && !secretAccessKey.isBlank();
    }

    public String getBucket() {
        return bucket;
    }

    public String getAccountId() {
        return accountId;
    }

    public boolean uploadFile(String objectKey, Path filePath, String contentType) {
        if (!isEnabled() || filePath == null || !Files.exists(filePath)) {
            return false;
        }
        try {
            return uploadBytes(objectKey, Files.readAllBytes(filePath), contentType);
        } catch (Exception ex) {
            log.warn("R2 uploadFile failed for {}: {}", objectKey, ex.getMessage());
            return false;
        }
    }

    public boolean uploadBytes(String objectKey, byte[] payload, String contentType) {
        if (!isEnabled() || objectKey == null || objectKey.isBlank() || payload == null) {
            return false;
        }
        try {
            String cleanKey = objectKey.replaceFirst("^/+", "");
            String canonicalUri = "/" + bucket + "/" + encodePath(cleanKey);
            HttpResponse<byte[]> resp = sendSigned(
                    "PUT",
                    canonicalUri,
                    "",
                    payload,
                    contentType != null ? contentType : "application/octet-stream");
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                log.info("Uploaded {} ({} bytes) to R2 bucket={}", cleanKey, payload.length, bucket);
                return true;
            }
            log.warn("R2 PUT failed status={} key={}", resp.statusCode(), cleanKey);
        } catch (Exception ex) {
            log.warn("R2 uploadBytes error for {}: {}", objectKey, ex.getMessage());
        }
        return false;
    }

    public byte[] downloadBytes(String objectKey) {
        if (!isEnabled() || objectKey == null || objectKey.isBlank()) {
            return null;
        }
        try {
            String cleanKey = objectKey.replaceFirst("^/+", "");
            String canonicalUri = "/" + bucket + "/" + encodePath(cleanKey);
            HttpResponse<byte[]> resp = sendSigned("GET", canonicalUri, "", new byte[0], null);
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                return resp.body();
            }
        } catch (Exception ex) {
            log.warn("R2 downloadBytes error for {}: {}", objectKey, ex.getMessage());
        }
        return null;
    }

    public boolean deleteObject(String objectKey) {
        if (!isEnabled() || objectKey == null || objectKey.isBlank()) {
            return false;
        }
        try {
            String cleanKey = objectKey.replaceFirst("^/+", "");
            String canonicalUri = "/" + bucket + "/" + encodePath(cleanKey);
            HttpResponse<byte[]> resp = sendSigned("DELETE", canonicalUri, "", new byte[0], null);
            return resp.statusCode() >= 200 && resp.statusCode() < 300;
        } catch (Exception ex) {
            log.warn("R2 deleteObject error for {}: {}", objectKey, ex.getMessage());
            return false;
        }
    }

    public List<R2ObjectSummary> listObjects(String prefix, int maxKeys) {
        List<R2ObjectSummary> items = new ArrayList<>();
        if (!isEnabled()) {
            return items;
        }
        try {
            int limit = Math.min(Math.max(1, maxKeys), 1000);
            StringBuilder qs = new StringBuilder("list-type=2&max-keys=").append(limit);
            if (prefix != null && !prefix.isBlank()) {
                qs.append("&prefix=").append(urlEncode(prefix.trim()));
            }
            // AWS SigV4 requires query params sorted alphabetically: list-type, max-keys, prefix
            String canonicalQuery = "list-type=2&max-keys=" + limit
                    + (prefix != null && !prefix.isBlank() ? "&prefix=" + urlEncode(prefix.trim()) : "");

            HttpResponse<byte[]> resp = sendSigned("GET", "/" + bucket, canonicalQuery, new byte[0], null);
            if (resp.statusCode() >= 200 && resp.statusCode() < 300 && resp.body() != null) {
                DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
                dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
                Document doc = dbf.newDocumentBuilder().parse(new ByteArrayInputStream(resp.body()));
                NodeList contents = doc.getElementsByTagName("Contents");
                for (int i = 0; i < contents.getLength(); i++) {
                    Element el = (Element) contents.item(i);
                    String key = textOf(el, "Key");
                    long size = Long.parseLong(textOf(el, "Size", "0"));
                    String lastModified = textOf(el, "LastModified");
                    items.add(new R2ObjectSummary(key, size, lastModified));
                }
            }
        } catch (Exception ex) {
            log.warn("R2 listObjects error: {}", ex.getMessage());
        }
        return items;
    }

    private HttpResponse<byte[]> sendSigned(
            String method,
            String canonicalUri,
            String canonicalQuery,
            byte[] payload,
            String contentType) throws Exception {
        String host = accountId + ".r2.cloudflarestorage.com";
        String url = "https://" + host + canonicalUri
                + (canonicalQuery != null && !canonicalQuery.isEmpty() ? "?" + canonicalQuery : "");

        ZonedDateTime now = ZonedDateTime.now(ZoneOffset.UTC);
        String amzDate = AMZ_DATE.format(now);
        String dateStamp = DATE_STAMP.format(now);
        String payloadHash = sha256Hex(payload);

        String canonicalHeaders = "host:" + host + "\n"
                + "x-amz-content-sha256:" + payloadHash + "\n"
                + "x-amz-date:" + amzDate + "\n";
        String signedHeaders = "host;x-amz-content-sha256;x-amz-date";
        String canonicalRequest = method + "\n"
                + canonicalUri + "\n"
                + (canonicalQuery != null ? canonicalQuery : "") + "\n"
                + canonicalHeaders + "\n"
                + signedHeaders + "\n"
                + payloadHash;

        String scope = dateStamp + "/auto/s3/aws4_request";
        String stringToSign = "AWS4-HMAC-SHA256\n" + amzDate + "\n" + scope + "\n"
                + sha256Hex(canonicalRequest.getBytes(StandardCharsets.UTF_8));

        byte[] signingKey = getSignatureKey(secretAccessKey, dateStamp, "auto", "s3");
        String signature = bytesToHex(hmacSha256(signingKey, stringToSign));

        String authorization = "AWS4-HMAC-SHA256 Credential=" + accessKeyId + "/" + scope
                + ", SignedHeaders=" + signedHeaders + ", Signature=" + signature;

        HttpRequest.Builder rb = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(30))
                .header("Host", host)
                .header("x-amz-content-sha256", payloadHash)
                .header("x-amz-date", amzDate)
                .header("Authorization", authorization);

        if (contentType != null) {
            rb.header("Content-Type", contentType);
        }

        if ("PUT".equals(method)) {
            rb.PUT(HttpRequest.BodyPublishers.ofByteArray(payload));
        } else if ("DELETE".equals(method)) {
            rb.DELETE();
        } else {
            rb.GET();
        }

        return httpClient.send(rb.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private static String textOf(Element parent, String tag) {
        return textOf(parent, tag, "");
    }

    private static String textOf(Element parent, String tag, String fallback) {
        NodeList list = parent.getElementsByTagName(tag);
        if (list.getLength() > 0 && list.item(0) != null) {
            return list.item(0).getTextContent();
        }
        return fallback;
    }

    private static String encodePath(String key) {
        String[] parts = key.split("/");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append("/");
            sb.append(urlEncode(parts[i]));
        }
        return sb.toString();
    }

    private static String urlEncode(String val) {
        return URLEncoder.encode(val, StandardCharsets.UTF_8)
                .replace("+", "%20")
                .replace("*", "%2A")
                .replace("%7E", "~");
    }

    private static byte[] hmacSha256(byte[] key, String data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] getSignatureKey(String key, String dateStamp, String region, String service) throws Exception {
        byte[] kDate = hmacSha256(("AWS4" + key).getBytes(StandardCharsets.UTF_8), dateStamp);
        byte[] kRegion = hmacSha256(kDate, region);
        byte[] kService = hmacSha256(kRegion, service);
        return hmacSha256(kService, "aws4_request");
    }

    private static String sha256Hex(byte[] data) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        return bytesToHex(md.digest(data));
    }

    private static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
