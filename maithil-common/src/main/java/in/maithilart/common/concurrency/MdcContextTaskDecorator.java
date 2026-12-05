package in.maithilart.common.concurrency;

import java.util.Map;

import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;

/**
 * Propagates SLF4J MDC context (traceId, userId, jobId, executionId) into worker threads
 * and guarantees clean teardown to avoid ThreadLocal leaks across pooled threads.
 */
public class MdcContextTaskDecorator implements TaskDecorator {

	@Override
	public Runnable decorate(Runnable runnable) {
		Map<String, String> callerContext = MDC.getCopyOfContextMap();
		return () -> {
			Map<String, String> previousWorkerContext = MDC.getCopyOfContextMap();
			try {
				if (callerContext != null) {
					MDC.setContextMap(callerContext);
				} else {
					MDC.clear();
				}
				runnable.run();
			} finally {
				if (previousWorkerContext != null) {
					MDC.setContextMap(previousWorkerContext);
				} else {
					MDC.clear();
				}
			}
		};
	}
}
