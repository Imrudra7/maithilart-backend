package in.maithilart.common.batch;

import java.util.Map;

/**
 * Root contract ("Bean job ka baap") for all batch jobs across MaithilArt microservices.
 * Any Spring bean implementing this interface is automatically discovered and executable via internal batch APIs.
 */
public interface MaithilBatchJob {

	BatchJobExecutionResult execute(Map<String, Object> parameters) throws Exception;

	default String getDescription() {
		return "";
	}
}
