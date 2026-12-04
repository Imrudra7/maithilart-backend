package in.maithilart.common.batch;

import java.time.Instant;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.support.AopUtils;
import org.springframework.context.ApplicationContext;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.exception.MaithilException;

/**
 * Discovers and executes {@link MaithilBatchJob} Spring beans in the host microservice.
 */
public class MaithilBatchJobDispatcher {

	private static final Logger log = LoggerFactory.getLogger(MaithilBatchJobDispatcher.class);

	private final ApplicationContext applicationContext;

	public MaithilBatchJobDispatcher(ApplicationContext applicationContext) {
		this.applicationContext = applicationContext;
	}

	public List<BatchBeanDescriptor> listAvailableBeans() {
		Map<String, MaithilBatchJob> beans = applicationContext.getBeansOfType(MaithilBatchJob.class);
		return beans.entrySet().stream()
				.map(entry -> {
					Class<?> targetClass = AopUtils.getTargetClass(entry.getValue());
					return new BatchBeanDescriptor(
							entry.getKey(),
							targetClass.getSimpleName(),
							entry.getValue().getDescription());
				})
				.sorted(Comparator.comparing(BatchBeanDescriptor::getBeanName))
				.toList();
	}

	public BatchBeanExecutionResponse execute(BatchBeanExecutionRequest request) {
		if (request == null || request.getBeanName() == null || request.getBeanName().isBlank()) {
			throw new MaithilException(MaithilConstants.INVALID_DATA, "beanName is required for batch execution");
		}

		String beanName = request.getBeanName().trim();
		Map<String, MaithilBatchJob> availableBeans = applicationContext.getBeansOfType(MaithilBatchJob.class);
		MaithilBatchJob jobBean = availableBeans.get(beanName);

		if (jobBean == null) {
			throw new MaithilException(
					MaithilConstants.DATA_NOT_FOUND,
					"No MaithilBatchJob bean found with name '" + beanName + "'");
		}

		Map<String, Object> params = request.getParameters() != null
				? request.getParameters()
				: Collections.emptyMap();

		log.info("Executing MaithilBatchJob bean [{}] for jobCode [{}], executionId [{}]",
				beanName, request.getJobCode(), request.getExecutionId());

		try {
			BatchJobExecutionResult result = jobBean.execute(params);
			if (result == null) {
				result = BatchJobExecutionResult.ok("Executed successfully");
			}

			return new BatchBeanExecutionResponse(
					beanName,
					request.getJobCode(),
					request.getExecutionId(),
					result.isSuccess(),
					result.getMessage(),
					result.getProcessedCount(),
					result.getData(),
					Instant.now());
		} catch (MaithilException ex) {
			throw ex;
		} catch (Exception ex) {
			log.error("Batch bean [{}] execution failed: {}", beanName, ex.getMessage(), ex);
			return new BatchBeanExecutionResponse(
					beanName,
					request.getJobCode(),
					request.getExecutionId(),
					false,
					ex.getMessage() != null ? ex.getMessage() : "Batch bean execution failed",
					0L,
					null,
					Instant.now());
		}
	}
}
