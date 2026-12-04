package in.maithilart.auth.batch;

import in.maithilart.auth.entity.User;
import in.maithilart.auth.repository.UserRepository;
import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Component("unlockTemporaryLockedAccountsJob")
public class UnlockTemporaryLockedAccountsJob implements MaithilBatchJob {

    private final UserRepository userRepository;

    public UnlockTemporaryLockedAccountsJob(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public String getDescription() {
        return "Unlocks accounts locked due to failed login attempts once lockDurationMinutes has elapsed (params: lockDurationMinutes=30, dryRun=false).";
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int lockDurationMinutes = Math.max(5, BatchParamHelper.getInt(parameters, "lockDurationMinutes", 30));
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", false);
        Instant threshold = Instant.now().minus(lockDurationMinutes, ChronoUnit.MINUTES);

        List<User> lockedUsers = userRepository.findByAccountLockedTrue();
        int unlocked = 0;
        List<String> affectedEmails = new ArrayList<>();

        for (User user : lockedUsers) {
            Instant lastModified = user.getUpdatedAt() != null ? user.getUpdatedAt() : user.getCreatedAt();
            if (lastModified == null || lastModified.isBefore(threshold)) {
                affectedEmails.add(user.getEmail());
                if (!dryRun) {
                    user.setAccountLocked(false);
                    user.setFailedLoginAttempts(0);
                    userRepository.save(user);
                    unlocked++;
                }
            }
        }

        return BatchJobExecutionResult.ok(
                dryRun
                        ? String.format("Dry-run: %d locked accounts eligible for unlock.", affectedEmails.size())
                        : String.format("Unlocked %d temporarily locked accounts out of %d locked.", unlocked, lockedUsers.size()),
                dryRun ? affectedEmails.size() : unlocked,
                Map.of(
                        "dryRun", dryRun,
                        "lockDurationMinutes", lockDurationMinutes,
                        "totalLockedUsers", lockedUsers.size(),
                        "eligibleCount", affectedEmails.size(),
                        "unlockedCount", unlocked,
                        "affectedEmails", affectedEmails
                ));
    }
}
