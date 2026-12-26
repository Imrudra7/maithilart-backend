package in.maithilart.batch.service;

import java.net.URI;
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
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Lightweight Cloudflare R2 (S3-compatible) uploader using AWS SigV4 with zero extra SDK dependencies.
 */
@Service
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
            @Value("${maithil.r2.enabled:false}") boolean enabled,
            @Value("${maithil.r2.account-id:}") String accountId,
            @Value("${maithil.r2.access-key-id:}") String accessKeyId,
            @Value("${maithil.r2.secret-access-key:}") String secretAccessKey,
            @Value("${maithil.r2.bucket:maithilart-backups}") String bucket) {
        this.enabled = enabled;
        this.accountId = accountId;
        this.accessKeyId = accessKeyId;
        this.secretAccessKey = secretAccessKey;
        this.bucket = bucket;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    public boolean isEnabled() {
        return enabled && !accountId.isBlank() && !accessKeyId.isBlank() && !secretAccessKey.isBlank();
    }

    public boolean uploadFile(String objectKey, Path filePath, String contentType) {
        if (!isEnabled() || filePath == null || !Files.exists(filePath)) {
            return false;
        }
        try {
            byte[] payload = Files.readAllBytes(filePath);
            String host = accountId.trim() + ".r2.cloudflarestorage.com";
            String canonicalUri = "/" + bucket.trim() + "/" + objectKey.replaceFirst("^/+", "");
            String url = "https://" + host + canonicalUri;

            ZonedDateTime now = ZonedDateTime.now(ZoneOffset.UTC);
            String amzDate = AMZ_DATE.format(now);
            String dateStamp = DATE_STAMP.format(now);
            String payloadHash = sha256Hex(payload);

            String canonicalHeaders = "host:" + host + "\n"
                    + "x-amz-content-sha256:" + payloadHash + "\n"
                    + "x-amz-date:" + amzDate + "\n";
            String signedHeaders = "host;x-amz-content-sha256;x-amz-date";
            String canonicalRequest = "PUT\n" + canonicalUri + "\n\n"
                    + canonicalHeaders + "\n" + signedHeaders + "\n" + payloadHash;

            String scope = dateStamp + "/auto/s3/aws4_request";
            String stringToSign = "AWS4-HMAC-SHA256\n" + amzDate + "\n" + scope + "\n"
                    + sha256Hex(canonicalRequest.getBytes(StandardCharsets.UTF_8));

            byte[] signingKey = getSignatureKey(secretAccessKey.trim(), dateStamp, "auto", "s3");
            String signature = bytesToHex(hmacSha256(signingKey, stringToSign));

            String authorization = "AWS4-HMAC-SHA256 Credential=" + accessKeyId.trim() + "/" + scope
                    + ", SignedHeaders=" + signedHeaders + ", Signature=" + signature;

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(30))
                    .header("Host", host)
                    .header("Content-Type", contentType != null ? contentType : "application/octet-stream")
                    .header("x-amz-content-sha256", payloadHash)
                    .header("x-amz-date", amzDate)
                    .header("Authorization", authorization)
                    .PUT(HttpRequest.BodyPublishers.ofByteArray(payload))
                    .build();

            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                log.info("Uploaded {} to Cloudflare R2 bucket={}", objectKey, bucket);
                return true;
            }
            log.warn("R2 upload failed status={} body={}", resp.statusCode(), resp.body());
        } catch (Exception ex) {
            log.warn("R2 upload error for {}: {}", objectKey, ex.getMessage());
        }
        return false;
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
