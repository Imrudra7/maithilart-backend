package in.maithilart.user.batch;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.user.repository.UserActivityEventRepository;

@Component("cleanupUserActivityEventsJob")
public class CleanupUserActivityEventsJob implements MaithilBatchJob {

    private final UserActivityEventRepository eventRepository;

    public CleanupUserActivityEventsJob(UserActivityEventRepository eventRepository) {
        this.eventRepository = eventRepository;
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int retentionDays = parseInt(parameters != null && parameters.get("retentionDays") != null
                ? parameters.get("retentionDays").toString() : null, 30);
        boolean dryRun = parameters != null && parameters.get("dryRun") != null
                && Boolean.parseBoolean(parameters.get("dryRun").toString());

        Instant cutoff = Instant.now().minus(retentionDays, ChronoUnit.DAYS);
        long affected = dryRun
                ? eventRepository.countByCreatedAtBefore(cutoff)
                : eventRepository.deleteByCreatedAtBefore(cutoff);

        String msg = (dryRun ? "[DRY RUN] Would delete " : "Deleted ")
                + affected + " user activity events older than " + retentionDays + " days";

        return BatchJobExecutionResult.ok(msg, (int) Math.min(Integer.MAX_VALUE, affected), Map.of(
                "dryRun", dryRun,
                "retentionDays", retentionDays,
                "cutoffAt", cutoff.toString(),
                "deletedCount", affected
        ));
    }

    private int parseInt(String val, int fallback) {
        try {
            return val != null && !val.isBlank() ? Integer.parseInt(val.trim()) : fallback;
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }
}
