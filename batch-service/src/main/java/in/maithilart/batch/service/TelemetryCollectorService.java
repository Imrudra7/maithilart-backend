package in.maithilart.batch.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

@Service
public class TelemetryCollectorService {

    private static final Logger log = LoggerFactory.getLogger(TelemetryCollectorService.class);
    private static final int MAX_POINTS = 180; // 30 minutes at 10s interval

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final ExecutorService pollExecutor;
    private final Map<String, String> serviceUrls;

    private final Map<String, Deque<Map<String, Object>>> serviceHistory = new ConcurrentHashMap<>();
    private final Map<String, Map<String, Object>> latestByService = new ConcurrentHashMap<>();
    private final Map<String, Double> lastHttpCountByService = new ConcurrentHashMap<>();
    private final Deque<Map<String, Object>> fleetHistory = new ConcurrentLinkedDeque<>();

    @Value("${maithil.internal.secret:}")
    private String internalSecret;

    public TelemetryCollectorService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .build();
        this.pollExecutor = Executors.newFixedThreadPool(6);

        Map<String, String> urls = new LinkedHashMap<>();
        urls.put("api-gateway", resolveUrl("API_GATEWAY_URL", "http://localhost:8083"));
        urls.put("auth-service", resolveUrl("AUTH_SERVICE_URL", "http://localhost:8082"));
        urls.put("user-service", resolveUrl("USER_SERVICE_URL", "http://localhost:8084"));
        urls.put("product-service", resolveUrl("PRODUCT_SERVICE_URL", "http://localhost:8085"));
        urls.put("cart-service", resolveUrl("CART_SERVICE_URL", "http://localhost:8086"));
        urls.put("order-service", resolveUrl("ORDER_SERVICE_URL", "http://localhost:8087"));
        urls.put("payment-service", resolveUrl("PAYMENT_SERVICE_URL", "http://localhost:8088"));
        urls.put("inventory-service", resolveUrl("INVENTORY_SERVICE_URL", "http://localhost:8089"));
        urls.put("notification-service", resolveUrl("NOTIFICATION_SERVICE_URL", "http://localhost:8090"));
        urls.put("maithil-eventbus", resolveUrl("EVENTBUS_SERVICE_URL", "http://localhost:8091"));
        urls.put("batch-service", resolveUrl("BATCH_SERVICE_URL", "http://localhost:9000"));
        this.serviceUrls = Collections.unmodifiableMap(urls);
    }

    private String resolveUrl(String envKey, String fallback) {
        String val = System.getenv(envKey);
        if (val != null && !val.isBlank()) {
            return val.endsWith("/") ? val.substring(0, val.length() - 1) : val;
        }
        return fallback;
    }

    @Scheduled(fixedRate = 10_000, initialDelay = 3_000)
    public void collectSnapshot() {
        String ts = Instant.now().toString();
        List<CompletableFuture<Map<String, Object>>> futures = new ArrayList<>();

        for (Map.Entry<String, String> entry : serviceUrls.entrySet()) {
            String name = entry.getKey();
            String baseUrl = entry.getValue();
            futures.add(CompletableFuture.supplyAsync(() -> pollService(name, baseUrl, ts), pollExecutor));
        }

        int upCount = 0;
        double totalRps = 0.0;
        double latencySum = 0.0;
        int latencyCount = 0;
        double totalHeapUsedMb = 0.0;
        double totalHeapMaxMb = 0.0;
        double totalCpuPct = 0.0;
        int cpuCount = 0;
        long totalThreads = 0L;
        long totalDbActive = 0L;
        double totalGcMs = 0.0;

        for (CompletableFuture<Map<String, Object>> f : futures) {
            try {
                Map<String, Object> pt = f.get(4, TimeUnit.SECONDS);
                String name = String.valueOf(pt.get("service"));
                latestByService.put(name, pt);

                Deque<Map<String, Object>> q = serviceHistory.computeIfAbsent(name, k -> new ConcurrentLinkedDeque<>());
                q.addLast(pt);
                while (q.size() > MAX_POINTS) {
                    q.pollFirst();
                }

                if ("UP".equals(pt.get("status"))) {
                    upCount++;
                    totalRps += toDouble(pt.get("rps"));
                    double avgLat = toDouble(pt.get("avgLatencyMs"));
                    if (avgLat > 0) {
                        latencySum += avgLat;
                        latencyCount++;
                    }
                    totalHeapUsedMb += toDouble(pt.get("heapUsedMb"));
                    totalHeapMaxMb += toDouble(pt.get("heapMaxMb"));
                    totalCpuPct += toDouble(pt.get("cpuPct"));
                    cpuCount++;
                    totalThreads += (long) toDouble(pt.get("threads"));
                    totalDbActive += (long) toDouble(pt.get("dbActive"));
                    totalGcMs += toDouble(pt.get("gcPauseMs"));
                }
            } catch (Exception ex) {
                log.debug("Telemetry poll future failed: {}", ex.getMessage());
            }
        }

        Map<String, Object> fleetPt = new LinkedHashMap<>();
        fleetPt.put("timestamp", ts);
        fleetPt.put("upCount", upCount);
        fleetPt.put("totalServices", serviceUrls.size());
        fleetPt.put("rps", round2(totalRps));
        fleetPt.put("avgLatencyMs", latencyCount > 0 ? round2(latencySum / latencyCount) : 0.0);
        fleetPt.put("heapUsedMb", round1(totalHeapUsedMb));
        fleetPt.put("heapMaxMb", round1(totalHeapMaxMb));
        fleetPt.put("cpuPct", cpuCount > 0 ? round1(totalCpuPct / cpuCount) : 0.0);
        fleetPt.put("threads", totalThreads);
        fleetPt.put("dbActive", totalDbActive);
        fleetPt.put("gcPauseMs", round2(totalGcMs));

        fleetHistory.addLast(fleetPt);
        while (fleetHistory.size() > MAX_POINTS) {
            fleetHistory.pollFirst();
        }
    }

    private Map<String, Object> pollService(String name, String baseUrl, String ts) {
        Map<String, Object> pt = new LinkedHashMap<>();
        pt.put("service", name);
        pt.put("timestamp", ts);

        long t0 = System.nanoTime();
        JsonNode healthNode = getJson(baseUrl + "/actuator/health");
        long pingMs = (System.nanoTime() - t0) / 1_000_000L;

        boolean isUp = healthNode != null && "UP".equalsIgnoreCase(healthNode.path("status").asText());
        pt.put("status", isUp ? "UP" : "DOWN");
        pt.put("pingMs", isUp ? pingMs : 0L);

        if (!isUp) {
            pt.put("heapUsedMb", 0.0);
            pt.put("heapMaxMb", 0.0);
            pt.put("heapPct", 0.0);
            pt.put("nonHeapUsedMb", 0.0);
            pt.put("nonHeapMaxMb", 0.0);
            pt.put("nonHeapPct", 0.0);
            pt.put("diskTotalGb", 0.0);
            pt.put("diskFreeGb", 0.0);
            pt.put("diskUsedPct", 0.0);
            pt.put("uptimeSeconds", 0L);
            pt.put("cpuPct", 0.0);
            pt.put("systemCpuPct", 0.0);
            pt.put("threads", 0);
            pt.put("rps", 0.0);
            pt.put("avgLatencyMs", 0.0);
            pt.put("dbActive", 0);
            pt.put("dbMax", 0);
            pt.put("gcPauseMs", 0.0);
            pt.put("healthComponents", Map.of());
            return pt;
        }

        double heapUsedBytes = readMetricValue(baseUrl + "/actuator/metrics/jvm.memory.used?tag=area:heap", "VALUE");
        double heapMaxBytes = readMetricValue(baseUrl + "/actuator/metrics/jvm.memory.max?tag=area:heap", "VALUE");
        double heapUsedMb = heapUsedBytes / (1024.0 * 1024.0);
        double heapMaxMb = heapMaxBytes > 0 ? heapMaxBytes / (1024.0 * 1024.0) : 0.0;
        double heapPct = heapMaxMb > 0 ? (heapUsedMb / heapMaxMb) * 100.0 : 0.0;

        double nonHeapUsedBytes = readMetricValue(baseUrl + "/actuator/metrics/jvm.memory.used?tag=area:nonheap", "VALUE");
        double nonHeapMaxBytes = readMetricValue(baseUrl + "/actuator/metrics/jvm.memory.max?tag=area:nonheap", "VALUE");
        double nonHeapUsedMb = nonHeapUsedBytes / (1024.0 * 1024.0);
        double nonHeapMaxMb = nonHeapMaxBytes > 0 ? nonHeapMaxBytes / (1024.0 * 1024.0) : 0.0;
        double nonHeapPct = nonHeapMaxMb > 0 ? (nonHeapUsedMb / nonHeapMaxMb) * 100.0 : 0.0;

        double diskTotalBytes = readMetricValue(baseUrl + "/actuator/metrics/disk.total", "VALUE");
        double diskFreeBytes = readMetricValue(baseUrl + "/actuator/metrics/disk.free", "VALUE");
        double diskTotalGb = diskTotalBytes > 0 ? diskTotalBytes / (1024.0 * 1024.0 * 1024.0) : 0.0;
        double diskFreeGb = diskFreeBytes > 0 ? diskFreeBytes / (1024.0 * 1024.0 * 1024.0) : 0.0;
        double diskUsedPct = diskTotalGb > 0 ? ((diskTotalGb - diskFreeGb) / diskTotalGb) * 100.0 : 0.0;

        long uptimeSeconds = (long) readMetricValue(baseUrl + "/actuator/metrics/process.uptime", "VALUE");

        double cpuRatio = readMetricValue(baseUrl + "/actuator/metrics/process.cpu.usage", "VALUE");
        double cpuPct = cpuRatio >= 0 ? cpuRatio * 100.0 : 0.0;
        double sysCpuRatio = readMetricValue(baseUrl + "/actuator/metrics/system.cpu.usage", "VALUE");
        double systemCpuPct = sysCpuRatio >= 0 ? sysCpuRatio * 100.0 : 0.0;

        int threads = (int) readMetricValue(baseUrl + "/actuator/metrics/jvm.threads.live", "VALUE");

        JsonNode httpNode = getJson(baseUrl + "/actuator/metrics/http.server.requests");
        double httpCount = extractStatistic(httpNode, "COUNT");
        double httpTotalTimeSec = extractStatistic(httpNode, "TOTAL_TIME");
        double avgLatencyMs = httpCount > 0 ? (httpTotalTimeSec / httpCount) * 1000.0 : 0.0;

        double prevCount = lastHttpCountByService.getOrDefault(name, httpCount);
        double delta = Math.max(0.0, httpCount - prevCount);
        lastHttpCountByService.put(name, httpCount);
        double rps = delta / 10.0;

        int dbActive = (int) readMetricValue(baseUrl + "/actuator/metrics/hikaricp.connections.active", "VALUE");
        int dbMax = (int) readMetricValue(baseUrl + "/actuator/metrics/hikaricp.connections.max", "VALUE");

        JsonNode gcNode = getJson(baseUrl + "/actuator/metrics/jvm.gc.pause");
        double gcCount = extractStatistic(gcNode, "COUNT");
        double gcTotalSec = extractStatistic(gcNode, "TOTAL_TIME");
        double gcAvgMs = gcCount > 0 ? (gcTotalSec / gcCount) * 1000.0 : 0.0;

        pt.put("heapUsedMb", round1(heapUsedMb));
        pt.put("heapMaxMb", round1(heapMaxMb));
        pt.put("heapPct", round1(heapPct));
        pt.put("nonHeapUsedMb", round1(nonHeapUsedMb));
        pt.put("nonHeapMaxMb", round1(nonHeapMaxMb));
        pt.put("nonHeapPct", round1(nonHeapPct));
        pt.put("diskTotalGb", round2(diskTotalGb));
        pt.put("diskFreeGb", round2(diskFreeGb));
        pt.put("diskUsedPct", round1(diskUsedPct));
        pt.put("uptimeSeconds", Math.max(0L, uptimeSeconds));
        pt.put("cpuPct", round1(cpuPct));
        pt.put("systemCpuPct", round1(systemCpuPct));
        pt.put("threads", threads);
        pt.put("rps", round2(rps));
        pt.put("avgLatencyMs", round2(avgLatencyMs));
        pt.put("dbActive", Math.max(0, dbActive));
        pt.put("dbMax", Math.max(0, dbMax));
        pt.put("gcPauseMs", round2(gcAvgMs));

        Map<String, String> components = new LinkedHashMap<>();
        JsonNode compNode = healthNode.path("components");
        if (compNode.isObject()) {
            compNode.fields().forEachRemaining(e ->
                    components.put(e.getKey(), e.getValue().path("status").asText("UNKNOWN")));
        }
        pt.put("healthComponents", components);
        return pt;
    }

    private double readMetricValue(String url, String stat) {
        JsonNode node = getJson(url);
        return extractStatistic(node, stat);
    }

    private double extractStatistic(JsonNode node, String stat) {
        if (node == null || !node.has("measurements")) return 0.0;
        for (JsonNode m : node.get("measurements")) {
            if (stat.equalsIgnoreCase(m.path("statistic").asText())) {
                double v = m.path("value").asDouble(0.0);
                return Double.isFinite(v) ? v : 0.0;
            }
        }
        return 0.0;
    }

    private JsonNode getJson(String url) {
        try {
            HttpRequest.Builder rb = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(2))
                    .GET();
            if (internalSecret != null && !internalSecret.isBlank()) {
                rb.header("X-Internal-Secret", internalSecret);
            }
            HttpResponse<String> resp = httpClient.send(rb.build(), HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300 && resp.body() != null) {
                return objectMapper.readTree(resp.body());
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public Map<String, Object> getOverview(int windowMinutes) {
        if (fleetHistory.isEmpty()) {
            collectSnapshot();
        }
        int maxPoints = Math.min(MAX_POINTS, Math.max(6, windowMinutes * 6));
        List<Map<String, Object>> series = sliceTail(fleetHistory, maxPoints);
        List<Map<String, Object>> services = new ArrayList<>();
        for (String name : serviceUrls.keySet()) {
            Map<String, Object> latest = latestByService.get(name);
            if (latest != null) {
                services.add(latest);
            }
        }
        Map<String, Object> latestFleet = series.isEmpty() ? Map.of() : series.get(series.size() - 1);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("summary", latestFleet);
        result.put("host", readHostStats());
        result.put("services", services);
        result.put("series", series);
        return result;
    }

    private Map<String, Object> readHostStats() {
        Map<String, Object> host = new LinkedHashMap<>();
        try {
            java.lang.management.OperatingSystemMXBean os =
                    java.lang.management.ManagementFactory.getOperatingSystemMXBean();
            host.put("cpuCores", os.getAvailableProcessors());
            if (os instanceof com.sun.management.OperatingSystemMXBean sunOs) {
                double totalRamGb = sunOs.getTotalMemorySize() / (1024.0 * 1024.0 * 1024.0);
                double freeRamGb = sunOs.getFreeMemorySize() / (1024.0 * 1024.0 * 1024.0);
                double usedRamGb = Math.max(0.0, totalRamGb - freeRamGb);
                double ramUsedPct = totalRamGb > 0 ? (usedRamGb / totalRamGb) * 100.0 : 0.0;
                double sysCpu = sunOs.getCpuLoad();
                host.put("totalRamGb", round2(totalRamGb));
                host.put("usedRamGb", round2(usedRamGb));
                host.put("freeRamGb", round2(freeRamGb));
                host.put("ramUsedPct", round1(ramUsedPct));
                host.put("systemCpuPct", sysCpu >= 0 ? round1(sysCpu * 100.0) : 0.0);
            }
            java.io.File root = new java.io.File("/");
            if (!root.exists()) {
                root = new java.io.File(".");
            }
            double diskTotalGb = root.getTotalSpace() / (1024.0 * 1024.0 * 1024.0);
            double diskFreeGb = root.getUsableSpace() / (1024.0 * 1024.0 * 1024.0);
            double diskUsedGb = Math.max(0.0, diskTotalGb - diskFreeGb);
            double diskUsedPct = diskTotalGb > 0 ? (diskUsedGb / diskTotalGb) * 100.0 : 0.0;
            host.put("diskTotalGb", round2(diskTotalGb));
            host.put("diskUsedGb", round2(diskUsedGb));
            host.put("diskFreeGb", round2(diskFreeGb));
            host.put("diskUsedPct", round1(diskUsedPct));
        } catch (Exception ignored) {
        }
        return host;
    }

    public Map<String, Object> getServiceTelemetry(String serviceName, int windowMinutes) {
        if (!serviceHistory.containsKey(serviceName)) {
            collectSnapshot();
        }
        int maxPoints = Math.min(MAX_POINTS, Math.max(6, windowMinutes * 6));
        Deque<Map<String, Object>> q = serviceHistory.getOrDefault(serviceName, new ArrayDeque<>());
        List<Map<String, Object>> series = sliceTail(q, maxPoints);
        Map<String, Object> latest = latestByService.getOrDefault(serviceName, Map.of("service", serviceName, "status", "UNKNOWN"));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("service", serviceName);
        result.put("latest", latest);
        result.put("series", series);
        return result;
    }

    private List<Map<String, Object>> sliceTail(Deque<Map<String, Object>> deque, int maxPoints) {
        List<Map<String, Object>> all = new ArrayList<>(deque);
        int from = Math.max(0, all.size() - maxPoints);
        return all.subList(from, all.size());
    }

    private double toDouble(Object o) {
        if (o instanceof Number n) return n.doubleValue();
        return 0.0;
    }

    private double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
