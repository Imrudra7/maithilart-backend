package in.maithilart.common.batch;

import java.time.Instant;

public class BatchBeanExecutionResponse {

	private String beanName;
	private String jobCode;
	private String executionId;
	private boolean success;
	private String message;
	private long processedCount;
	private Object result;
	private Instant executedAt;

	public BatchBeanExecutionResponse() {
	}

	public BatchBeanExecutionResponse(String beanName, String jobCode, String executionId, boolean success,
			String message, long processedCount, Object result, Instant executedAt) {
		this.beanName = beanName;
		this.jobCode = jobCode;
		this.executionId = executionId;
		this.success = success;
		this.message = message;
		this.processedCount = processedCount;
		this.result = result;
		this.executedAt = executedAt;
	}

	public String getBeanName() {
		return beanName;
	}

	public void setBeanName(String beanName) {
		this.beanName = beanName;
	}

	public String getJobCode() {
		return jobCode;
	}

	public void setJobCode(String jobCode) {
		this.jobCode = jobCode;
	}

	public String getExecutionId() {
		return executionId;
	}

	public void setExecutionId(String executionId) {
		this.executionId = executionId;
	}

	public boolean isSuccess() {
		return success;
	}

	public void setSuccess(boolean success) {
		this.success = success;
	}

	public String getMessage() {
		return message;
	}

	public void setMessage(String message) {
		this.message = message;
	}

	public long getProcessedCount() {
		return processedCount;
	}

	public void setProcessedCount(long processedCount) {
		this.processedCount = processedCount;
	}

	public Object getResult() {
		return result;
	}

	public void setResult(Object result) {
		this.result = result;
	}

	public Instant getExecutedAt() {
		return executedAt;
	}

	public void setExecutedAt(Instant executedAt) {
		this.executedAt = executedAt;
	}
}
