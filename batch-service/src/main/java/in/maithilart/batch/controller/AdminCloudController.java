package in.maithilart.batch.controller;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import in.maithilart.batch.dto.response.ApiResponse;
import in.maithilart.common.storage.R2ObjectSummary;
import in.maithilart.common.storage.R2StorageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/batch/api/admin/v1/cloud")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Cloud & R2 Storage", description = "Live Cloudflare R2 bucket explorer, free-tier integration status, and zone analytics")
public class AdminCloudController {

    private final R2StorageService r2StorageService;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    private final boolean telegramEnabled;
    private final String smsMode;
    private final boolean turnstileEnabled;
    private final String cfApiToken;
    private final String cfZoneId;

    public AdminCloudController(
            R2StorageService r2StorageService,
            ObjectMapper objectMapper,
            @Value("${maithil.telegram.enabled:false}") boolean telegramEnabled,
            @Value("${notification.sms.provider:log}") String smsMode,
            @Value("${maithil.turnstile.enabled:false}") boolean turnstileEnabled,
            @Value("${maithil.cloudflare.api-token:}") String cfApiToken,
            @Value("${maithil.cloudflare.zone-id:}") String cfZoneId) {
        this.r2StorageService = r2StorageService;
        this.objectMapper = objectMapper;
        this.telegramEnabled = telegramEnabled;
        this.smsMode = smsMode;
        this.turnstileEnabled = turnstileEnabled;
        this.cfApiToken = cfApiToken != null ? cfApiToken.trim() : "";
        this.cfZoneId = cfZoneId != null ? cfZoneId.trim() : "";
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(4))
                .build();
    }

    @GetMapping("/status")
    @Operation(summary = "Get live status of Cloudflare R2, Turnstile, Telegram, SMS Gateway, and optional Zone Analytics")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getStatus() {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("r2", Map.of(
                "enabled", r2StorageService.isEnabled(),
                "bucket", r2StorageService.getBucket(),
                "freeLimitGb", 10));
        status.put("telegram", Map.of("enabled", telegramEnabled));
        status.put("smsGateway", Map.of("mode", smsMode, "webhookActive", "webhook".equalsIgnoreCase(smsMode)));
        status.put("turnstile", Map.of("enabled", turnstileEnabled));
        status.put("zoneAnalytics", fetchCloudflareZoneStats());
        return ResponseEntity.ok(ApiResponse.ok(status, "Cloud integration status fetched"));
    }

    @GetMapping("/r2/objects")
    @Operation(summary = "List objects in Cloudflare R2 bucket")
    public ResponseEntity<ApiResponse<Map<String, Object>>> listObjects(
            @RequestParam(required = false, defaultValue = "") String prefix,
            @RequestParam(defaultValue = "200") int maxKeys) {
        List<R2ObjectSummary> objects = r2StorageService.listObjects(prefix, maxKeys);
        long totalBytes = objects.stream().mapToLong(R2ObjectSummary::sizeBytes).sum();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("enabled", r2StorageService.isEnabled());
        data.put("bucket", r2StorageService.getBucket());
        data.put("count", objects.size());
        data.put("totalBytes", totalBytes);
        data.put("objects", objects);
        return ResponseEntity.ok(ApiResponse.ok(data, "R2 objects listed"));
    }

    @PostMapping(value = "/r2/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload a file to Cloudflare R2 bucket")
    public ResponseEntity<ApiResponse<Map<String, Object>>> uploadObject(
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false, defaultValue = "uploads/") String prefix) throws Exception {
        if (!r2StorageService.isEnabled()) {
            return ResponseEntity.badRequest().body(ApiResponse.<Map<String, Object>>builder()
                    .success(false).message("Cloudflare R2 is not enabled in .env").build());
        }
        String cleanPrefix = prefix == null ? "" : prefix.replaceFirst("^/+", "");
        if (!cleanPrefix.isEmpty() && !cleanPrefix.endsWith("/")) {
            cleanPrefix += "/";
        }
        String filename = file.getOriginalFilename() != null ? file.getOriginalFilename() : "upload.bin";
        String key = cleanPrefix + filename;
        boolean ok = r2StorageService.uploadBytes(key, file.getBytes(), file.getContentType());
        if (!ok) {
            return ResponseEntity.internalServerError().body(ApiResponse.<Map<String, Object>>builder()
                    .success(false).message("Failed to upload to R2").build());
        }
        return ResponseEntity.ok(ApiResponse.ok(Map.of("key", key, "sizeBytes", file.getSize()), "Uploaded to R2"));
    }

    @GetMapping("/r2/download")
    @Operation(summary = "Download an object from Cloudflare R2")
    public ResponseEntity<byte[]> downloadObject(@RequestParam String key) {
        byte[] bytes = r2StorageService.downloadBytes(key);
        if (bytes == null) {
            return ResponseEntity.notFound().build();
        }
        String filename = key.contains("/") ? key.substring(key.lastIndexOf('/') + 1) : key;
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(bytes);
    }

    @DeleteMapping("/r2/objects")
    @Operation(summary = "Delete an object from Cloudflare R2")
    public ResponseEntity<ApiResponse<Map<String, Object>>> deleteObject(@RequestParam String key) {
        boolean deleted = r2StorageService.deleteObject(key);
        if (!deleted) {
            return ResponseEntity.badRequest().body(ApiResponse.<Map<String, Object>>builder()
                    .success(false).message("Could not delete object").build());
        }
        return ResponseEntity.ok(ApiResponse.ok(Map.of("deleted", key), "Deleted from R2"));
    }

    private Map<String, Object> fetchCloudflareZoneStats() {
        Map<String, Object> res = new LinkedHashMap<>();
        if (cfApiToken.isEmpty() || cfZoneId.isEmpty()) {
            res.put("configured", false);
            return res;
        }
        res.put("configured", true);
        try {
            String since = Instant.now().minus(24, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS).toString();
            String until = Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
            String query = "query { viewer { zones(filter: {zoneTag: \"" + cfZoneId
                    + "\"}) { httpRequests1hGroups(limit: 24, orderBy: [datetime_ASC], filter: {datetime_geq: \"" + since
                    + "\", datetime_lt: \"" + until + "\"}) { dimensions { datetime } uniq { uniques } sum { requests cachedRequests bytes pageViews threats } } } } }";

            String body = objectMapper.writeValueAsString(Map.of("query", query));
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create("https://api.cloudflare.com/client/v4/graphql"))
                    .timeout(Duration.ofSeconds(5))
                    .header("Authorization", "Bearer " + cfApiToken)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300 && resp.body() != null) {
                JsonNode root = objectMapper.readTree(resp.body());
                JsonNode groups = root.path("data").path("viewer").path("zones").path(0).path("httpRequests1hGroups");
                long requests = 0, cached = 0, bytes = 0, threats = 0, uniques = 0, pageViews = 0;
                java.util.List<Map<String, Object>> hourlySeries = new java.util.ArrayList<>();
                if (groups.isArray()) {
                    for (JsonNode g : groups) {
                        JsonNode sum = g.path("sum");
                        long r = sum.path("requests").asLong(0);
                        long c = sum.path("cachedRequests").asLong(0);
                        long t = sum.path("threats").asLong(0);
                        requests += r;
                        cached += c;
                        bytes += sum.path("bytes").asLong(0);
                        threats += t;
                        pageViews += sum.path("pageViews").asLong(0);
                        uniques += g.path("uniq").path("uniques").asLong(0);

                        Map<String, Object> pt = new LinkedHashMap<>();
                        pt.put("time", g.path("dimensions").path("datetime").asText(""));
                        pt.put("requests", r);
                        pt.put("cached", c);
                        pt.put("threats", t);
                        hourlySeries.add(pt);
                    }
                }
                double cacheHitPct = requests > 0 ? Math.round((cached * 1000.0) / requests) / 10.0 : 0.0;
                res.put("requests24h", requests);
                res.put("cachedRequests24h", cached);
                res.put("cacheHitRatioPct", cacheHitPct);
                res.put("uniqueVisitors24h", uniques);
                res.put("pageViews24h", pageViews);
                res.put("bandwidthMb24h", Math.round((bytes / (1024.0 * 1024.0)) * 100.0) / 100.0);
                res.put("threatsBlocked24h", threats);
                res.put("hourlySeries", hourlySeries);
            }
        } catch (Exception ex) {
            res.put("error", ex.getMessage());
        }
        return res;
    }
}
