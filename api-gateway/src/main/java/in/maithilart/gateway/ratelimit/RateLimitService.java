package in.maithilart.gateway.ratelimit;

import java.time.Duration;
import java.util.Collections;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import in.maithilart.common.cache.MaithilCacheManager;

/**
 * Distributed Atomic Redis Token Bucket rate limiter (Lua-backed) with smooth burst handling
 * and automatic fallback to MaithilCacheManager if StringRedisTemplate is unavailable.
 */
@Service
public class RateLimitService {
    private static final Logger log = LoggerFactory.getLogger(RateLimitService.class);

    private static final DefaultRedisScript<List> TOKEN_BUCKET_SCRIPT = new DefaultRedisScript<>(
            "local key = KEYS[1]\n"
            + "local capacity = tonumber(ARGV[1])\n"
            + "local refillRate = tonumber(ARGV[2])\n"
            + "local nowMs = tonumber(ARGV[3])\n"
            + "local ttlSec = tonumber(ARGV[4])\n"
            + "local data = redis.call('HMGET', key, 'tokens', 'ts')\n"
            + "local tokens = tonumber(data[1])\n"
            + "local lastTs = tonumber(data[2])\n"
            + "if tokens == nil then\n"
            + "  tokens = capacity\n"
            + "  lastTs = nowMs\n"
            + "else\n"
            + "  local elapsedSec = math.max(0, (nowMs - lastTs) / 1000.0)\n"
            + "  tokens = math.min(capacity, tokens + (elapsedSec * refillRate))\n"
            + "  lastTs = nowMs\n"
            + "end\n"
            + "local allowed = 0\n"
            + "local retryAfter = 0\n"
            + "if tokens >= 1.0 then\n"
            + "  tokens = tokens - 1.0\n"
            + "  allowed = 1\n"
            + "else\n"
            + "  retryAfter = math.ceil((1.0 - tokens) / math.max(0.0001, refillRate))\n"
            + "end\n"
            + "redis.call('HMSET', key, 'tokens', tostring(tokens), 'ts', tostring(lastTs))\n"
            + "redis.call('EXPIRE', key, ttlSec)\n"
            + "return {allowed, math.floor(tokens), retryAfter}\n",
            List.class
    );

    public record RateLimitDecision(boolean allowed, long limit, long remaining, long retryAfterSeconds) {
    }

    private final MaithilCacheManager cacheManager;
    private final RateLimitProperties properties;
    private final StringRedisTemplate redisTemplate;

    public RateLimitService(
            RateLimitProperties properties,
            MaithilCacheManager cacheManager,
            @Autowired(required = false) StringRedisTemplate redisTemplate) {
        this.cacheManager = cacheManager;
        this.properties = properties;
        this.redisTemplate = redisTemplate;
    }

    public boolean isAllowed(String key) {
        return evaluate(key, properties.getMaxRequests(), properties.getWindow()).allowed();
    }

    public boolean isAuthAllowed(String key) {
        return evaluate(key, properties.getAuthMaxRequests(), properties.getAuthWindow()).allowed();
    }

    public RateLimitDecision evaluateDefault(String key) {
        return evaluate(key, properties.getMaxRequests(), properties.getWindow());
    }

    public RateLimitDecision evaluateAuth(String key) {
        return evaluate(key, properties.getAuthMaxRequests(), properties.getAuthWindow());
    }

    public boolean isAllowed(String key, long maxRequests, long windowSeconds) {
        return evaluate(key, maxRequests, windowSeconds).allowed();
    }

    public RateLimitDecision evaluate(String key, long maxRequests, long windowSeconds) {
        long capacity = Math.max(1L, maxRequests);
        long safeWindow = Math.max(1L, windowSeconds);
        double refillRate = (double) capacity / (double) safeWindow;

        if (redisTemplate != null) {
            try {
                @SuppressWarnings("unchecked")
                List<Object> res = redisTemplate.execute(
                        TOKEN_BUCKET_SCRIPT,
                        Collections.singletonList("rl:tb:" + key),
                        String.valueOf(capacity),
                        String.valueOf(refillRate),
                        String.valueOf(System.currentTimeMillis()),
                        String.valueOf(Math.max(10L, safeWindow * 2)));

                if (res != null && res.size() >= 3) {
                    long allowed = toLong(res.get(0));
                    long remaining = toLong(res.get(1));
                    long retryAfter = toLong(res.get(2));
                    return new RateLimitDecision(allowed == 1L, capacity, Math.max(0L, remaining), Math.max(0L, retryAfter));
                }
            } catch (Exception ex) {
                log.debug("TokenBucket Redis fallback for key={}: {}", key, ex.getMessage());
            }
        }

        long count = cacheManager.increment(key);
        if (count == 1) {
            cacheManager.expire(key, Duration.ofSeconds(safeWindow));
        }
        boolean allowed = count <= capacity;
        long remaining = Math.max(0L, capacity - count);
        return new RateLimitDecision(allowed, capacity, remaining, allowed ? 0L : safeWindow);
    }

    private static long toLong(Object val) {
        if (val instanceof Number n) {
            return n.longValue();
        }
        return Long.parseLong(String.valueOf(val));
    }
}
