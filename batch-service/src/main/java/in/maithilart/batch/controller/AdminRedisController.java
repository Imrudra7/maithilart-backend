package in.maithilart.batch.controller;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import org.springframework.data.redis.connection.DataType;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import in.maithilart.batch.dto.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/batch/api/admin/v1/redis")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Redis Cache Manager", description = "Live Redis server telemetry, namespace sections, key explorer, and cache management")
public class AdminRedisController {

    private final StringRedisTemplate redisTemplate;

    public AdminRedisController(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @GetMapping("/overview")
    @Operation(summary = "Get live Redis server stats and keyspace section breakdown")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getOverview() {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> stats = new LinkedHashMap<>();

        Long dbSize = redisTemplate.execute((RedisConnection conn) -> conn.serverCommands().dbSize());
        Properties info = redisTemplate.execute((RedisConnection conn) -> conn.serverCommands().info());

        stats.put("dbSize", dbSize != null ? dbSize : 0L);
        if (info != null) {
            stats.put("version", info.getProperty("redis_version", "unknown"));
            stats.put("uptimeSeconds", parseLong(info.getProperty("uptime_in_seconds", "0")));
            stats.put("usedMemoryHuman", info.getProperty("used_memory_human", "0B"));
            stats.put("usedMemoryPeakHuman", info.getProperty("used_memory_peak_human", "0B"));
            stats.put("connectedClients", parseLong(info.getProperty("connected_clients", "0")));
            stats.put("opsPerSec", parseLong(info.getProperty("instantaneous_ops_per_sec", "0")));
            long hits = parseLong(info.getProperty("keyspace_hits", "0"));
            long misses = parseLong(info.getProperty("keyspace_misses", "0"));
            double hitRate = (hits + misses) > 0 ? Math.round((hits * 1000.0) / (hits + misses)) / 10.0 : 100.0;
            stats.put("keyspaceHits", hits);
            stats.put("keyspaceMisses", misses);
            stats.put("hitRatePct", hitRate);
        }

        // Count keys per logical namespace section via non-blocking SCAN
        Map<String, Long> sections = new LinkedHashMap<>();
        sections.put("products", 0L);
        sections.put("rateLimit", 0L);
        sections.put("auth", 0L);
        sections.put("idempotency", 0L);
        sections.put("other", 0L);

        List<String> sampled = scanKeys("*", 2000);
        for (String k : sampled) {
            String lower = k.toLowerCase();
            if (lower.startsWith("product:")) {
                sections.compute("products", (x, v) -> v + 1);
            } else if (lower.startsWith("rl:tb:")) {
                sections.compute("rateLimit", (x, v) -> v + 1);
            } else if (lower.contains("token") || lower.contains("auth") || lower.contains("session")) {
                sections.compute("auth", (x, v) -> v + 1);
            } else if (lower.startsWith("idempotency:") || lower.startsWith("idemp:")) {
                sections.compute("idempotency", (x, v) -> v + 1);
            } else {
                sections.compute("other", (x, v) -> v + 1);
            }
        }

        result.put("stats", stats);
        result.put("sections", sections);
        result.put("sampledCount", sampled.size());
        return ResponseEntity.ok(ApiResponse.ok(result, "Redis overview fetched"));
    }

    @GetMapping("/keys")
    @Operation(summary = "Scan Redis keys safely by pattern")
    public ResponseEntity<ApiResponse<Map<String, Object>>> listKeys(
            @RequestParam(defaultValue = "*") String pattern,
            @RequestParam(defaultValue = "200") int limit) {
        int safeLimit = Math.min(Math.max(1, limit), 500);
        String cleanPattern = (pattern == null || pattern.isBlank()) ? "*" : pattern.trim();

        List<String> keys = scanKeys(cleanPattern, safeLimit);
        List<Map<String, Object>> items = new ArrayList<>(keys.size());
        for (String k : keys) {
            DataType dt = redisTemplate.type(k);
            Long ttl = redisTemplate.getExpire(k, TimeUnit.SECONDS);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("key", k);
            row.put("type", dt != null ? dt.code().toUpperCase() : "NONE");
            row.put("ttlSeconds", ttl != null ? ttl : -1L);
            items.add(row);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("pattern", cleanPattern);
        data.put("count", items.size());
        data.put("keys", items);
        return ResponseEntity.ok(ApiResponse.ok(data, "Redis keys scanned"));
    }

    @GetMapping("/key")
    @Operation(summary = "Inspect a single Redis key value, type, and TTL")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getKey(@RequestParam String key) {
        if (key == null || key.isBlank() || Boolean.FALSE.equals(redisTemplate.hasKey(key))) {
            return ResponseEntity.notFound().build();
        }
        DataType dt = redisTemplate.type(key);
        Long ttl = redisTemplate.getExpire(key, TimeUnit.SECONDS);
        Object value;
        if (dt == DataType.HASH) {
            value = redisTemplate.opsForHash().entries(key);
        } else if (dt == DataType.LIST) {
            value = redisTemplate.opsForList().range(key, 0, 199);
        } else if (dt == DataType.SET) {
            value = redisTemplate.opsForSet().members(key);
        } else if (dt == DataType.ZSET) {
            Set<ZSetOperations.TypedTuple<String>> tuples = redisTemplate.opsForZSet().rangeWithScores(key, 0, 199);
            List<Map<String, Object>> zList = new ArrayList<>();
            if (tuples != null) {
                for (ZSetOperations.TypedTuple<String> t : tuples) {
                    zList.add(Map.of("member", t.getValue() != null ? t.getValue() : "", "score", t.getScore() != null ? t.getScore() : 0.0));
                }
            }
            value = zList;
        } else {
            value = redisTemplate.opsForValue().get(key);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("key", key);
        data.put("type", dt != null ? dt.code().toUpperCase() : "STRING");
        data.put("ttlSeconds", ttl != null ? ttl : -1L);
        data.put("value", value);
        return ResponseEntity.ok(ApiResponse.ok(data, "Redis key fetched"));
    }

    @PostMapping("/key")
    @Operation(summary = "Create or update a Redis STRING key with optional TTL")
    public ResponseEntity<ApiResponse<Map<String, Object>>> setKey(@RequestBody Map<String, Object> body) {
        String key = body.get("key") != null ? String.valueOf(body.get("key")).trim() : "";
        String value = body.get("value") != null ? String.valueOf(body.get("value")) : "";
        long ttlSeconds = body.get("ttlSeconds") instanceof Number n ? n.longValue() : -1L;

        if (key.isEmpty()) {
            return ResponseEntity.badRequest().body(ApiResponse.<Map<String, Object>>builder()
                    .success(false).message("Key is required").build());
        }

        if (ttlSeconds > 0) {
            redisTemplate.opsForValue().set(key, value, Duration.ofSeconds(ttlSeconds));
        } else {
            redisTemplate.opsForValue().set(key, value);
        }
        return ResponseEntity.ok(ApiResponse.ok(Map.of("key", key, "ttlSeconds", ttlSeconds), "Redis key saved"));
    }

    @DeleteMapping("/key")
    @Operation(summary = "Delete a single Redis key")
    public ResponseEntity<ApiResponse<Map<String, Object>>> deleteKey(@RequestParam String key) {
        boolean deleted = Boolean.TRUE.equals(redisTemplate.delete(key));
        return ResponseEntity.ok(ApiResponse.ok(Map.of("key", key, "deleted", deleted), "Redis key deleted"));
    }

    @DeleteMapping("/pattern")
    @Operation(summary = "Delete all Redis keys matching a specific prefix pattern")
    public ResponseEntity<ApiResponse<Map<String, Object>>> deleteByPattern(@RequestParam String pattern) {
        String clean = pattern != null ? pattern.trim() : "";
        if (clean.isEmpty() || "*".equals(clean)) {
            return ResponseEntity.badRequest().body(ApiResponse.<Map<String, Object>>builder()
                    .success(false).message("Wildcard '*' not allowed here; use /flush instead").build());
        }
        List<String> keys = scanKeys(clean, 5000);
        long deletedCount = 0;
        if (!keys.isEmpty()) {
            Long count = redisTemplate.delete(keys);
            deletedCount = count != null ? count : 0L;
        }
        return ResponseEntity.ok(ApiResponse.ok(
                Map.of("pattern", clean, "deletedCount", deletedCount),
                "Cleared " + deletedCount + " keys for " + clean));
    }

    @PostMapping("/flush")
    @Operation(summary = "Flush current Redis database (requires confirm=FLUSH)")
    public ResponseEntity<ApiResponse<Map<String, Object>>> flushDb(@RequestBody Map<String, String> body) {
        if (!"FLUSH".equals(body.get("confirm"))) {
            return ResponseEntity.badRequest().body(ApiResponse.<Map<String, Object>>builder()
                    .success(false).message("Confirmation string 'FLUSH' required").build());
        }
        redisTemplate.execute((RedisConnection conn) -> {
            conn.serverCommands().flushDb();
            return null;
        });
        return ResponseEntity.ok(ApiResponse.ok(Map.of("flushed", true), "Redis DB flushed"));
    }

    private List<String> scanKeys(String pattern, int maxKeys) {
        List<String> keys = new ArrayList<>();
        redisTemplate.execute((RedisConnection conn) -> {
            ScanOptions opts = ScanOptions.scanOptions().match(pattern).count(250).build();
            try (Cursor<byte[]> cursor = conn.keyCommands().scan(opts)) {
                while (cursor.hasNext() && keys.size() < maxKeys) {
                    keys.add(new String(cursor.next(), StandardCharsets.UTF_8));
                }
            } catch (Exception ignored) {
            }
            return null;
        });
        return keys;
    }

    private static long parseLong(String s) {
        try {
            return Long.parseLong(s.trim());
        } catch (Exception e) {
            return 0L;
        }
    }
}
