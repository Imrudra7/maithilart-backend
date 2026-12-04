package in.maithilart.batch.demo;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;

@Component("simulatedFailureTestJob")
public class SimulatedFailureTestJob implements MaithilBatchJob {

    @Override
    public String getDescription() {
        return "Intentional failure/retry QA test bean for testing FAILED execution logs, alerts, and error drawers (params: shouldFail=true, throwException=false, reason=QA simulated failure).";
    }

    @Override
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        boolean shouldFail = BatchParamHelper.getBoolean(parameters, "shouldFail", true);
        boolean throwException = BatchParamHelper.getBoolean(parameters, "throwException", false);
        String reason = BatchParamHelper.getString(parameters, "reason", "QA simulated batch job failure");

        if (!shouldFail) {
            return BatchJobExecutionResult.ok(
                    "SimulatedFailureTestJob passed because shouldFail=false.",
                    1,
                    Map.of("shouldFail", false, "timestamp", Instant.now().toString()));
        }

        if (throwException) {
            throw new IllegalStateException(reason);
        }
        return BatchJobExecutionResult.fail(reason);
    }
}
