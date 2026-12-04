package in.maithilart.user.batch;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.user.entity.UserProfile;
import in.maithilart.user.repository.UserProfileRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@Component("normalizeUserProfilesJob")
public class NormalizeUserProfilesJob implements MaithilBatchJob {

    private final UserProfileRepository userProfileRepository;

    public NormalizeUserProfilesJob(UserProfileRepository userProfileRepository) {
        this.userProfileRepository = userProfileRepository;
    }

    @Override
    public String getDescription() {
        return "Normalizes profile emails (lowercase/trim), full names (collapse whitespace), and cleans blank address entries (params: dryRun=true).";
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", true);
        List<UserProfile> profiles = userProfileRepository.findAll();
        int candidates = 0;
        int updated = 0;

        for (UserProfile profile : profiles) {
            boolean dirty = false;

            if (profile.getEmail() != null) {
                String normalizedEmail = profile.getEmail().trim().toLowerCase(Locale.ROOT);
                if (!Objects.equals(normalizedEmail, profile.getEmail())) {
                    dirty = true;
                    if (!dryRun) {
                        profile.setEmail(normalizedEmail);
                    }
                }
            }

            if (profile.getFullName() != null) {
                String normalizedName = profile.getFullName().trim().replaceAll("\\s+", " ");
                if (!Objects.equals(normalizedName, profile.getFullName())) {
                    dirty = true;
                    if (!dryRun) {
                        profile.setFullName(normalizedName);
                    }
                }
            }

            if (profile.getPhoneNumber() != null) {
                String normalizedPhone = profile.getPhoneNumber().trim();
                if (!Objects.equals(normalizedPhone, profile.getPhoneNumber())) {
                    dirty = true;
                    if (!dryRun) {
                        profile.setPhoneNumber(normalizedPhone);
                    }
                }
            }

            if (dirty) {
                candidates++;
                if (!dryRun) {
                    profile.setUpdatedAt(Instant.now());
                    userProfileRepository.save(profile);
                    updated++;
                }
            }
        }

        return BatchJobExecutionResult.ok(
                dryRun
                        ? String.format("Dry-run: %d of %d user profiles need normalization.", candidates, profiles.size())
                        : String.format("Normalized %d of %d user profiles.", updated, profiles.size()),
                dryRun ? candidates : updated,
                Map.of(
                        "dryRun", dryRun,
                        "totalProfiles", profiles.size(),
                        "profilesNeedingCleanup", candidates,
                        "profilesUpdated", updated
                ));
    }
}
