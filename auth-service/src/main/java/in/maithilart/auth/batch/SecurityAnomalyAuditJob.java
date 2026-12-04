package in.maithilart.auth.batch;

import in.maithilart.auth.entity.User;
import in.maithilart.auth.repository.RefreshTokenRepository;
import in.maithilart.auth.repository.UserRepository;
import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

@Component("securityAnomalyAuditJob")
public class SecurityAnomalyAuditJob implements MaithilBatchJob {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;

    public SecurityAnomalyAuditJob(UserRepository userRepository,
                                   RefreshTokenRepository refreshTokenRepository) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
    }

    @Override
    public String getDescription() {
        return "Generates security posture snapshot: disabled accounts, locked accounts, elevated failed logins, stale passwords, and token counts.";
    }

    @Override
    @Transactional(readOnly = true)
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int failedAttemptThreshold = Math.max(1, BatchParamHelper.getInt(parameters, "failedAttemptThreshold", 3));
        int passwordMaxAgeDays = Math.max(30, BatchParamHelper.getInt(parameters, "passwordMaxAgeDays", 180));
        Instant passwordCutoff = Instant.now().minus(passwordMaxAgeDays, ChronoUnit.DAYS);

        List<User> users = userRepository.findAll();
        long disabled = 0;
        long locked = 0;
        long highFailedAttempts = 0;
        long stalePasswords = 0;

        for (User u : users) {
            if (!u.isEnabled()) {
                disabled++;
            }
            if (u.isAccountLocked()) {
                locked++;
            }
            if (u.getFailedLoginAttempts() >= failedAttemptThreshold) {
                highFailedAttempts++;
            }
            Instant pwdDate = u.getPasswordChangedAt() != null ? u.getPasswordChangedAt() : u.getCreatedAt();
            if (pwdDate != null && pwdDate.isBefore(passwordCutoff)) {
                stalePasswords++;
            }
        }

        long totalTokens = refreshTokenRepository.count();

        Map<String, Object> report = Map.of(
                "totalUsers", users.size(),
                "disabledUsers", disabled,
                "lockedUsers", locked,
                "highFailedAttemptUsers", highFailedAttempts,
                "stalePasswordUsers", stalePasswords,
                "totalRefreshTokens", totalTokens
        );

        return BatchJobExecutionResult.ok(
                String.format("Security audit across %d users: %d locked, %d disabled, %d high-failed-attempts.",
                        users.size(), locked, disabled, highFailedAttempts),
                users.size(),
                report);
    }
}
