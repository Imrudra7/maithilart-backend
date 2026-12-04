package in.maithilart.user.batch;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.user.entity.UserProfile;
import in.maithilart.user.repository.UserProfileRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

@Component("inactiveUserEngagementDigestJob")
public class InactiveUserEngagementDigestJob implements MaithilBatchJob {

    private final UserProfileRepository userProfileRepository;

    public InactiveUserEngagementDigestJob(UserProfileRepository userProfileRepository) {
        this.userProfileRepository = userProfileRepository;
    }

    @Override
    public String getDescription() {
        return "Audits user profiles for completeness (missing phone/address/bio) and inactive staleness (params: inactiveDays=30).";
    }

    @Override
    @Transactional(readOnly = true)
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int inactiveDays = Math.max(1, BatchParamHelper.getInt(parameters, "inactiveDays", 30));
        Instant cutoff = Instant.now().minus(inactiveDays, ChronoUnit.DAYS);

        List<UserProfile> profiles = userProfileRepository.findAll();
        long missingPhone = 0;
        long missingAddress = 0;
        long staleProfiles = 0;

        for (UserProfile p : profiles) {
            if (p.getPhoneNumber() == null || p.getPhoneNumber().isBlank()) {
                missingPhone++;
            }
            if (p.getAddress() == null || p.getAddress().isEmpty()) {
                missingAddress++;
            }
            Instant lastTouch = p.getUpdatedAt() != null ? p.getUpdatedAt() : p.getCreatedAt();
            if (lastTouch != null && lastTouch.isBefore(cutoff)) {
                staleProfiles++;
            }
        }

        Map<String, Object> metrics = Map.of(
                "inactiveDays", inactiveDays,
                "totalProfiles", profiles.size(),
                "missingPhoneCount", missingPhone,
                "missingAddressCount", missingAddress,
                "staleProfilesCount", staleProfiles
        );

        return BatchJobExecutionResult.ok(
                String.format("User engagement digest: %d total profiles, %d missing address, %d stale (>%dd).",
                        profiles.size(), missingAddress, staleProfiles, inactiveDays),
                profiles.size(),
                metrics);
    }
}
