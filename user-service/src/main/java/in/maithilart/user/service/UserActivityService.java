package in.maithilart.user.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import in.maithilart.user.dto.UserActivityTrackRequest;
import in.maithilart.user.entity.UserActivityEvent;
import in.maithilart.user.repository.UserActivityEventRepository;

@Service
public class UserActivityService {

    private static final Logger log = LoggerFactory.getLogger(UserActivityService.class);
    public static final String LIVE_USERS_ZSET_KEY = "live:users:active";
    public static final String LIVE_USER_META_PREFIX = "live:user:meta:";
    private static final Duration PRESENCE_TTL = Duration.ofMinutes(5);

    private final StringRedisTemplate redisTemplate;
    private final UserActivityEventRepository eventRepository;
    private final ObjectMapper objectMapper;

    public UserActivityService(StringRedisTemplate redisTemplate,
                               UserActivityEventRepository eventRepository,
                               ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.eventRepository = eventRepository;
        this.objectMapper = objectMapper;
    }

    @Async
    public void trackEventAsync(String userId, String email, String fullName, String roles,
                                UserActivityTrackRequest request, String ipAddress, String userAgent) {
        if (userId == null || userId.isBlank() || request == null || request.getEventType() == null) {
            return;
        }
        try {
            String eventType = request.getEventType().trim().toUpperCase();
            String target = truncate(request.getTarget(), 500);
            recordPresence(userId, email, fullName, roles, target, eventType, ipAddress);

            UserActivityEvent entity = new UserActivityEvent();
            entity.setUserId(userId);
            entity.setUserEmail(truncate(email, 180));
            entity.setUserFullName(truncate(fullName, 180));
            entity.setEventType(truncate(eventType, 64));
            entity.setTarget(target);
            entity.setIpAddress(truncate(ipAddress, 64));
            entity.setUserAgent(truncate(userAgent, 300));
            if (request.getMetadata() != null && !request.getMetadata().isEmpty()) {
                entity.setMetadata(objectMapper.writeValueAsString(request.getMetadata()));
            }
            eventRepository.save(entity);
        } catch (Exception ex) {
            log.warn("Failed to track activity for userId={}: {}", userId, ex.getMessage());
        }
    }

    public void recordPresence(String userId, String email, String fullName, String roles,
                               String lastPath, String lastEvent, String ipAddress) {
        if (userId == null || userId.isBlank()) {
            return;
        }
        try {
            long now = System.currentTimeMillis();
            redisTemplate.opsForZSet().add(LIVE_USERS_ZSET_KEY, userId, now);

            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("userId", userId);
            meta.put("email", email != null ? email : "");
            meta.put("fullName", fullName != null ? fullName : "");
            meta.put("roles", roles != null ? roles : "");
            meta.put("lastPath", lastPath != null ? lastPath : "");
            meta.put("lastEvent", lastEvent != null ? lastEvent : "API_CALL");
            meta.put("ipAddress", ipAddress != null ? ipAddress : "");
            meta.put("lastSeenAt", Instant.ofEpochMilli(now).toString());

            redisTemplate.opsForValue().set(
                    LIVE_USER_META_PREFIX + userId,
                    objectMapper.writeValueAsString(meta),
                    PRESENCE_TTL);
        } catch (Exception ex) {
            log.debug("Redis presence update skipped for userId={}: {}", userId, ex.getMessage());
        }
    }

    public Map<String, Object> getLiveUsers(int windowMinutes) {
        int clampedMinutes = Math.max(1, Math.min(60, windowMinutes));
        long cutoffMs = System.currentTimeMillis() - (clampedMinutes * 60_000L);

        try {
            redisTemplate.opsForZSet().removeRangeByScore(LIVE_USERS_ZSET_KEY, 0, cutoffMs);
            Set<String> activeIds = redisTemplate.opsForZSet().reverseRange(LIVE_USERS_ZSET_KEY, 0, 199);

            List<Map<String, Object>> users = new ArrayList<>();
            if (activeIds != null) {
                for (String uid : activeIds) {
                    String raw = redisTemplate.opsForValue().get(LIVE_USER_META_PREFIX + uid);
                    if (raw != null && !raw.isBlank()) {
                        users.add(objectMapper.readValue(raw, new TypeReference<Map<String, Object>>() {}));
                    } else {
                        redisTemplate.opsForZSet().remove(LIVE_USERS_ZSET_KEY, uid);
                    }
                }
            }
            redisTemplate.opsForZSet().removeRangeByScore("live:visitors:ips", 0, cutoffMs);
            Set<String> activeIps = redisTemplate.opsForZSet().reverseRange("live:visitors:ips", 0, 199);
            List<Map<String, Object>> visitorIps = new ArrayList<>();
            if (activeIps != null) {
                for (String ip : activeIps) {
                    String rawIp = redisTemplate.opsForValue().get("live:visitor:ip:" + ip);
                    if (rawIp != null && !rawIp.isBlank()) {
                        visitorIps.add(objectMapper.readValue(rawIp, new TypeReference<Map<String, Object>>() {}));
                    } else {
                        redisTemplate.opsForZSet().remove("live:visitors:ips", ip);
                    }
                }
            }

            return Map.of(
                    "count", users.size(),
                    "windowMinutes", clampedMinutes,
                    "users", users,
                    "visitorIpCount", visitorIps.size(),
                    "visitorIps", visitorIps
            );
        } catch (Exception ex) {
            log.warn("Failed to read live users from Redis: {}", ex.getMessage());
            return Map.of("count", 0, "windowMinutes", clampedMinutes, "users", List.of(), "visitorIpCount", 0, "visitorIps", List.of());
        }
    }

    public Page<UserActivityEvent> getEvents(String userId, int page, int size) {
        PageRequest pageable = PageRequest.of(Math.max(0, page), Math.max(1, Math.min(100, size)));
        if (userId != null && !userId.isBlank()) {
            return eventRepository.findByUserIdOrderByCreatedAtDesc(userId.trim(), pageable);
        }
        return eventRepository.findAllByOrderByCreatedAtDesc(pageable);
    }

    private String truncate(String val, int maxLen) {
        if (val == null) return null;
        return val.length() <= maxLen ? val : val.substring(0, maxLen);
    }
}
