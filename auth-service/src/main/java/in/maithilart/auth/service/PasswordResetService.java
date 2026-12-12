package in.maithilart.auth.service;

import in.maithilart.auth.dto.PasswordResetEventPayload;
import in.maithilart.auth.entity.PasswordResetToken;
import in.maithilart.auth.entity.User;
import in.maithilart.auth.exception.PasswordResetRateLimitException;
import in.maithilart.auth.repository.PasswordResetTokenRepository;
import in.maithilart.auth.repository.RefreshTokenRepository;
import in.maithilart.auth.repository.UserRepository;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.exception.MaithilException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;

@Service
public class PasswordResetService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);
    private static final int TOKEN_BYTES = 32;
    private static final int EXPIRY_MINUTES = 30;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordResetEventBridge eventBridge;
    private final StringRedisTemplate redisTemplate;

    @Value("${auth.password-reset.max-per-email-per-day:2}")
    private int maxPerEmailPerDay = 2;

    @Value("${auth.password-reset.max-per-ip-per-day:2}")
    private int maxPerIpPerDay = 2;

    @Value("${auth.password-reset.window-hours:24}")
    private int limitWindowHours = 24;

    public PasswordResetService(
            UserRepository userRepository,
            PasswordResetTokenRepository tokenRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            PasswordResetEventBridge eventBridge,
            @Autowired(required = false) StringRedisTemplate redisTemplate) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.eventBridge = eventBridge;
        this.redisTemplate = redisTemplate;
    }

    /**
     * Initiates an async, event-driven password reset.
     * Intentionally silent if email does not exist (anti-enumeration).
     */
    @Transactional
    public void requestPasswordReset(String rawEmail, String requestIp) {
        if (rawEmail == null || rawEmail.isBlank()) {
            return;
        }
        String normalizedEmail = rawEmail.trim().toLowerCase(Locale.ROOT);
        String safeIp = (requestIp != null && !requestIp.isBlank())
                ? (requestIp.length() > 64 ? requestIp.substring(0, 64) : requestIp.trim())
                : "unknown";

        enforceRateLimits(normalizedEmail, safeIp);

        Optional<User> userOpt = userRepository.findByEmail(normalizedEmail);
        if (userOpt.isEmpty()) {
            log.debug("Password reset requested for non-existent email (silently ignored)");
            return;
        }

        User user = userOpt.get();
        if (!user.isEnabled()) {
            log.debug("Password reset ignored for disabled account userId={}", user.getId());
            return;
        }

        // DB-level fallback check in case Redis was unavailable
        Instant windowStart = Instant.now().minus(Math.max(1, limitWindowHours), ChronoUnit.HOURS);
        if (maxPerEmailPerDay > 0 && tokenRepository.countByUserIdAndCreatedAtAfter(user.getId(), windowStart) >= maxPerEmailPerDay) {
            throw new PasswordResetRateLimitException(
                    "Too many password reset requests for this email. You can request up to "
                            + maxPerEmailPerDay + " reset emails per " + limitWindowHours + " hours.");
        }

        Instant now = Instant.now();
        tokenRepository.invalidateAllActiveByUserId(user.getId(), now);

        String rawToken = generateSecureToken();
        String tokenHash = sha256Hex(rawToken);

        PasswordResetToken entity = new PasswordResetToken();
        entity.setUserId(user.getId());
        entity.setTokenHash(tokenHash);
        entity.setExpiresAt(now.plus(EXPIRY_MINUTES, ChronoUnit.MINUTES));
        entity.setRequestIp(safeIp);
        tokenRepository.save(entity);

        PasswordResetEventPayload payload = new PasswordResetEventPayload(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                rawToken,
                EXPIRY_MINUTES
        );
        eventBridge.publishPasswordResetRequested(payload);
        log.info("Published PASSWORD_RESET_REQUESTED event for userId={}", user.getId());
    }

    @Transactional(readOnly = true)
    public boolean isTokenValid(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return false;
        }
        return tokenRepository.findByTokenHash(sha256Hex(rawToken.trim()))
                .map(t -> !t.isUsed() && !t.isExpired())
                .orElse(false);
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        resetPassword(rawToken, newPassword, false);
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword, boolean logoutAllDevices) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new MaithilException(MaithilConstants.INVALID_DATA, "Reset link is invalid or has expired");
        }
        if (newPassword == null || newPassword.length() < 8) {
            throw new MaithilException(MaithilConstants.INVALID_DATA, "Password must be at least 8 characters long");
        }

        PasswordResetToken resetToken = tokenRepository.findByTokenHash(sha256Hex(rawToken.trim()))
                .orElseThrow(() -> new MaithilException(MaithilConstants.INVALID_DATA, "Reset link is invalid or has expired"));

        if (resetToken.isUsed() || resetToken.isExpired()) {
            throw new MaithilException(MaithilConstants.INVALID_DATA, "Reset link is invalid or has expired");
        }

        User user = userRepository.findById(resetToken.getUserId())
                .orElseThrow(() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND, "User account not found"));

        Instant now = Instant.now();
        user.setPassword(passwordEncoder.encode(newPassword));
        user.setPasswordChangedAt(now);
        user.setFailedLoginAttempts(0);
        user.setAccountLocked(false);
        userRepository.save(user);

        resetToken.setUsedAt(now);
        tokenRepository.save(resetToken);
        tokenRepository.invalidateAllActiveByUserId(user.getId(), now);

        if (logoutAllDevices) {
            refreshTokenRepository.revokeAllByUserId(user.getId());
            log.info("Password reset completed and all sessions revoked for userId={}", user.getId());
        } else {
            log.info("Password reset completed (existing sessions kept) for userId={}", user.getId());
        }
    }

    private void enforceRateLimits(String normalizedEmail, String safeIp) {
        int windowHrs = Math.max(1, limitWindowHours);
        Duration ttl = Duration.ofHours(windowHrs);

        boolean redisChecked = false;
        if (redisTemplate != null) {
            try {
                if (maxPerIpPerDay > 0 && !"unknown".equals(safeIp)) {
                    String ipKey = "pwd_reset:ip:" + sha256Hex(safeIp);
                    Long ipCount = redisTemplate.opsForValue().increment(ipKey);
                    if (ipCount != null && ipCount == 1L) {
                        redisTemplate.expire(ipKey, ttl);
                    }
                    if (ipCount != null && ipCount > maxPerIpPerDay) {
                        log.warn("Password reset IP rate limit exceeded (count={}, max={})", ipCount, maxPerIpPerDay);
                        throw new PasswordResetRateLimitException(
                                "Too many password reset requests from this device/IP. Limit is "
                                        + maxPerIpPerDay + " per " + windowHrs + " hours. Please try again later.");
                    }
                }

                if (maxPerEmailPerDay > 0) {
                    String emailKey = "pwd_reset:email:" + sha256Hex(normalizedEmail);
                    Long emailCount = redisTemplate.opsForValue().increment(emailKey);
                    if (emailCount != null && emailCount == 1L) {
                        redisTemplate.expire(emailKey, ttl);
                    }
                    if (emailCount != null && emailCount > maxPerEmailPerDay) {
                        log.warn("Password reset email rate limit exceeded (count={}, max={})", emailCount, maxPerEmailPerDay);
                        throw new PasswordResetRateLimitException(
                                "Too many password reset requests for this email. Limit is "
                                        + maxPerEmailPerDay + " per " + windowHrs + " hours. Please try again later.");
                    }
                }
                redisChecked = true;
            } catch (PasswordResetRateLimitException ex) {
                throw ex;
            } catch (Exception ex) {
                log.warn("Redis unavailable for password reset rate limit; falling back to DB check: {}", ex.getMessage());
            }
        }

        if (!redisChecked && maxPerIpPerDay > 0 && !"unknown".equals(safeIp)) {
            Instant windowStart = Instant.now().minus(windowHrs, ChronoUnit.HOURS);
            if (tokenRepository.countByRequestIpAndCreatedAtAfter(safeIp, windowStart) >= maxPerIpPerDay) {
                throw new PasswordResetRateLimitException(
                        "Too many password reset requests from this device/IP. Limit is "
                                + maxPerIpPerDay + " per " + windowHrs + " hours. Please try again later.");
            }
        }
    }

    private static String generateSecureToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
