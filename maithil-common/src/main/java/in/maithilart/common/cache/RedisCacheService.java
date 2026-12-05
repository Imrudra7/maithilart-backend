package in.maithilart.common.cache;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import in.maithilart.common.constants.MaithilConstants.CacheOperationNames;
import in.maithilart.common.observability.metrics.CacheMetrics;

@Service
public class RedisCacheService implements MaithilCacheManager {

	private static final Logger log = LoggerFactory.getLogger(RedisCacheService.class);

	private final RedisTemplate<String, Object> redisTemplate;
	private final ObjectMapper objectMapper;
	private final AtomicBoolean redisDownLogged = new AtomicBoolean(false);
	private final CacheMetrics cacheMetrics;
	private final boolean redisEnabled;
	private final Duration failureBackoff;
	private volatile Instant redisUnavailableUntil = Instant.EPOCH;

	public RedisCacheService(RedisTemplate<String, Object> redisTemplate, ObjectMapper objectMapper,
			CacheMetrics cacheMetrics,
			@Value("${maithil.cache.redis.enabled:true}") boolean redisEnabled,
			@Value("${maithil.cache.redis.failure-backoff-seconds:30}") long failureBackoffSeconds) {
		this.redisTemplate = redisTemplate;
		this.objectMapper = objectMapper;
		this.cacheMetrics = cacheMetrics;
		this.redisEnabled = redisEnabled;
		this.failureBackoff = Duration.ofSeconds(failureBackoffSeconds);
		log.info("Redis cache service initialized enabled={} connectionFactory={}", redisEnabled,
				redisTemplate.getConnectionFactory());
	}

	private boolean shouldUseRedis() {
		return redisEnabled && Instant.now().isAfter(redisUnavailableUntil);
	}

	private void markRedisUnavailable(Exception ex) {
		cacheMetrics.recordError();
		redisUnavailableUntil = Instant.now().plus(failureBackoff);
		if (redisDownLogged.compareAndSet(false, true)) {
			log.warn("Redis unavailable. Cache operations will be skipped for {} seconds.", failureBackoff.toSeconds(),
					ex);
		}
	}

	private void markRedisAvailable() {
		redisDownLogged.set(false);
	}

	@Override
	public <T> T get(String key, Class<T> type) {

		return cacheMetrics.recordOperation(CacheOperationNames.GET, () -> {

			if (!shouldUseRedis()) {
				cacheMetrics.recordMiss();
				return null;
			}

			Object value;
			try {

				value = redisTemplate.opsForValue().get(key);

				if (value == null) {

					cacheMetrics.recordMiss();
					return null;
				}

				cacheMetrics.recordHit();
				markRedisAvailable();

			} catch (DataAccessException ex) {

				markRedisUnavailable(ex);

				return null;
			} catch (Exception ex) {

				log.warn("Unexpected cache read error for key={}", key, ex);
				return null;
			}

			try {
				return objectMapper.convertValue(value, type);
			} catch (Exception ex) {
				log.warn("Cache value conversion failed for key={} targetType={}", key, type.getSimpleName(), ex);
				return null;
			}

		});

	}

	@Override
	public <T> T get(String key, TypeReference<T> typeReference) {
		return cacheMetrics.recordOperation(CacheOperationNames.GET, () -> {
			if (!shouldUseRedis()) {
				cacheMetrics.recordMiss();
				return null;
			}

			Object value;
			try {

				value = redisTemplate.opsForValue().get(key);

				if (value == null) {
				    cacheMetrics.recordMiss();
				    return null;
				}

				cacheMetrics.recordHit();
				markRedisAvailable();

			} catch (DataAccessException ex) {
				markRedisUnavailable(ex);

				return null;
			} catch (Exception ex) {
				log.warn("Unexpected cache read error for key={}", key, ex);
				return null;
			}

			try {
				return objectMapper.convertValue(value, typeReference);
			} catch (Exception ex) {
				log.warn("Cache value conversion failed for key={}", key, ex);
				return null;
			}
		});
	}

	@Override
	public <T> void put(String key, T value) {

		cacheMetrics.recordOperation(CacheOperationNames.PUT, () -> {

			if (!shouldUseRedis()) {
				return;
			}

			try {

				redisTemplate.opsForValue().set(key, value);

				cacheMetrics.recordPut();
				markRedisAvailable();

			} catch (DataAccessException ex) {

				markRedisUnavailable(ex);

			} catch (Exception ex) {

				log.warn("Cache serialization/write error for key={}", key, ex);
			}
		});
	}

	@Override
	public <T> void put(String key, T value, Duration ttl) {

		cacheMetrics.recordOperation(CacheOperationNames.PUT, () -> {

			if (!shouldUseRedis()) {
				return;
			}

			try {

				redisTemplate.opsForValue().set(key, value, ttl);

				cacheMetrics.recordPut();
				markRedisAvailable();

			} catch (DataAccessException ex) {

				markRedisUnavailable(ex);
			} catch (Exception ex) {

				log.warn("Cache serialization/write error for key={}", key, ex);
			}
		});
	}

	@Override
	public void delete(String key) {

		cacheMetrics.recordOperation(CacheOperationNames.DELETE, () -> {

			if (!shouldUseRedis()) {
				return;
			}

			try {

				redisTemplate.delete(key);

				cacheMetrics.recordDelete();
				markRedisAvailable();

			} catch (Exception ex) {

				markRedisUnavailable(ex);
			}
		});
	}

	@Override
	public boolean exists(String key) {

		return cacheMetrics.recordOperation(CacheOperationNames.EXISTS, () -> {

			if (!shouldUseRedis()) {
				cacheMetrics.recordMiss();
				return false;
			}

			try {

				Boolean exists = redisTemplate.hasKey(key);

				if (Boolean.TRUE.equals(exists)) {
					cacheMetrics.recordHit();
				} else {
					cacheMetrics.recordMiss();
				}

				markRedisAvailable();
				return Boolean.TRUE.equals(exists);

			} catch (Exception ex) {

				markRedisUnavailable(ex);

				return false; // Fail-open preserved
			}
		});
	}

	@Override
	public void expire(String key, Duration ttl) {

	    cacheMetrics.recordOperation(CacheOperationNames.EXPIRE, () -> {

	        if (!shouldUseRedis()) {
	            return;
	        }

	        try {

	            redisTemplate.expire(key, ttl);
	            markRedisAvailable();

	        } catch (Exception ex) {

	            markRedisUnavailable(ex);
	        }

	    });
	}

	public void clear() {

	    cacheMetrics.recordOperation(CacheOperationNames.CLEAR, () -> {

	        if (!shouldUseRedis()) {
	            return;
	        }

	        try {

	            redisTemplate.getConnectionFactory()
	                    .getConnection()
	                    .serverCommands()
	                    .flushDb();
	            markRedisAvailable();

	        } catch (Exception ex) {

	            markRedisUnavailable(ex);
	        }

	    });
	}

	@Override
	public long increment(String key) {

	    return cacheMetrics.recordOperation(CacheOperationNames.INCREMENT, () -> {

	        if (!shouldUseRedis()) {
	            return 1L;
	        }

	        try {

	            Long value = redisTemplate.opsForValue().increment(key);
	            markRedisAvailable();

	            return value == null ? 0L : value;

	        } catch (Exception ex) {

	            markRedisUnavailable(ex);

	            return 1L;
	        }
	    });
	}

	@Override
	public long increment(String key, long delta) {

	    return cacheMetrics.recordOperation(CacheOperationNames.INCREMENT, () -> {

	        if (!shouldUseRedis()) {
	            return delta;
	        }

	        try {

	            Long value = redisTemplate.opsForValue().increment(key, delta);
	            markRedisAvailable();

	            return value == null ? 0L : value;

	        } catch (Exception ex) {

	            markRedisUnavailable(ex);

	            return delta;
	        }
	    });
	}
	@Override
	public <T> boolean putIfAbsent(String key, T value, Duration ttl) {

	    return cacheMetrics.recordOperation(CacheOperationNames.SETNX, () -> {

	        if (!shouldUseRedis()) {
	            return true;
	        }

	        try {

	            Boolean success = redisTemplate.opsForValue()
	                    .setIfAbsent(key, value, ttl);
	            markRedisAvailable();

	            if (Boolean.TRUE.equals(success)) {
	                cacheMetrics.recordPut();
	            } else {
	                cacheMetrics.recordMiss();
	            }

	            return Boolean.TRUE.equals(success);

	        } catch (DataAccessException ex) {

	            markRedisUnavailable(ex);

	            // Fail Open
	            return true;
	        } catch (Exception ex) {

	            log.warn("Unexpected cache setIfAbsent error for key={}", key, ex);
	            return true;
	        }

	    });

	}

}
