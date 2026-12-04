package in.maithilart.batch.demo;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;

@Component("batchDiagnosticTestJob")
public class BatchDiagnosticTestJob implements MaithilBatchJob {

    private static final Logger log = LoggerFactory.getLogger(BatchDiagnosticTestJob.class);

    @Override
    public String getDescription() {
        return "Internal batch-service smoke test bean verifying MaithilBatchJob execution, parameter passing, and duration tracking (params: delayMs=500, itemCount=25, note=smoke-test).";
    }

    @Override
    public BatchJobExecutionResult execute(Map<String, Object> parameters) throws Exception {
        int delayMs = Math.max(0, Math.min(BatchParamHelper.getInt(parameters, "delayMs", 500), 15000));
        int itemCount = Math.max(1, BatchParamHelper.getInt(parameters, "itemCount", 25));
        String note = BatchParamHelper.getString(parameters, "note", "smoke-test");

        log.info("Running batchDiagnosticTestJob (delayMs={}, itemCount={}, note={})", delayMs, itemCount, note);
        if (delayMs > 0) {
            Thread.sleep(delayMs);
        }

        return BatchJobExecutionResult.ok(
                String.format("Internal batch diagnostic OK [note=%s, delayMs=%d, simulatedItems=%d]", note, delayMs, itemCount),
                itemCount,
                Map.of(
                        "note", note,
                        "delayMs", delayMs,
                        "simulatedItems", itemCount,
                        "completedAt", Instant.now().toString()
                ));
    }
}
