package in.maithilart.common.batch;

import java.util.Map;

public class BatchBeanExecutionRequest {

	private String jobCode;
	private String executionId;
	private String beanName;
	private Map<String, Object> parameters;

	public BatchBeanExecutionRequest() {
	}

	public BatchBeanExecutionRequest(String jobCode, String executionId, String beanName,
			Map<String, Object> parameters) {
		this.jobCode = jobCode;
		this.executionId = executionId;
		this.beanName = beanName;
		this.parameters = parameters;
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

	public String getBeanName() {
		return beanName;
	}

	public void setBeanName(String beanName) {
		this.beanName = beanName;
	}

	public Map<String, Object> getParameters() {
		return parameters;
	}

	public void setParameters(Map<String, Object> parameters) {
		this.parameters = parameters;
	}
}
