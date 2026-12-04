package in.maithilart.auth.batch;

import in.maithilart.auth.repository.RefreshTokenRepository;
import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

@Component("purgeExpiredRefreshTokensJob")
public class PurgeExpiredRefreshTokensJob implements MaithilBatchJob {

    private final RefreshTokenRepository refreshTokenRepository;

    public PurgeExpiredRefreshTokensJob(RefreshTokenRepository refreshTokenRepository) {
        this.refreshTokenRepository = refreshTokenRepository;
    }

    @Override
    public String getDescription() {
        return "Purges expired or revoked JWT refresh tokens older than graceDays (params: graceDays=1, dryRun=false).";
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int graceDays = Math.max(0, BatchParamHelper.getInt(parameters, "graceDays", 1));
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", false);

        Instant cutoff = Instant.now().minus(graceDays, ChronoUnit.DAYS);
        long eligible = refreshTokenRepository.countByExpiresAtBeforeOrRevokedTrue(cutoff);
        int deleted = 0;

        if (!dryRun && eligible > 0) {
            deleted = refreshTokenRepository.deleteExpiredOrRevoked(cutoff);
        }

        return BatchJobExecutionResult.ok(
                dryRun
                        ? String.format("Dry-run: %d expired/revoked refresh tokens eligible for purge.", eligible)
                        : String.format("Purged %d expired/revoked refresh tokens (cutoff=%s).", deleted, cutoff),
                dryRun ? eligible : deleted,
                Map.of(
                        "dryRun", dryRun,
                        "graceDays", graceDays,
                        "cutoff", cutoff.toString(),
                        "eligibleTokens", eligible,
                        "deletedTokens", deleted
                ));
    }
}
