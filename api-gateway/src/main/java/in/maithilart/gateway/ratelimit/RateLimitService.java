package in.maithilart.gateway.ratelimit;

import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;

import org.slf4j.Logger;

import in.maithilart.common.cache.MaithilCacheManager;

@Service
public class RateLimitService {
	private static final Logger log = LoggerFactory.getLogger(RateLimitService.class);

	private final MaithilCacheManager cacheManager;

	private final RateLimitProperties properties;

	public RateLimitService(RateLimitProperties properties, MaithilCacheManager cacheManager) {
		this.cacheManager = cacheManager;
		this.properties = properties;

	}

	public boolean isAllowed(String key) {
		return isAllowed(key, properties.getMaxRequests(), properties.getWindow());
	}

	public boolean isAuthAllowed(String key) {
		return isAllowed(key, properties.getAuthMaxRequests(), properties.getAuthWindow());
	}

	public boolean isAllowed(String key, long maxRequests, long windowSeconds) {
		long safeWindow = Math.max(1L, windowSeconds);
		long count = cacheManager.increment(key);
		log.debug("Rate limit check key={} count={} limit={}", key, count, maxRequests);
		if (count == 1) {
			cacheManager.expire(key, Duration.ofSeconds(safeWindow));
		}

		return count <= maxRequests;
	}
}
