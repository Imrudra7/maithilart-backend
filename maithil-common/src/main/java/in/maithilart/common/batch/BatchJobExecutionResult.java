package in.maithilart.common.batch;

public class BatchJobExecutionResult {

	private boolean success = true;
	private String message;
	private long processedCount = 0L;
	private Object data;

	public BatchJobExecutionResult() {
	}

	public BatchJobExecutionResult(boolean success, String message, long processedCount, Object data) {
		this.success = success;
		this.message = message;
		this.processedCount = processedCount;
		this.data = data;
	}

	public static BatchJobExecutionResult ok(String message) {
		return new BatchJobExecutionResult(true, message, 0L, null);
	}

	public static BatchJobExecutionResult ok(String message, long processedCount) {
		return new BatchJobExecutionResult(true, message, processedCount, null);
	}

	public static BatchJobExecutionResult ok(String message, long processedCount, Object data) {
		return new BatchJobExecutionResult(true, message, processedCount, data);
	}

	public static BatchJobExecutionResult fail(String message) {
		return new BatchJobExecutionResult(false, message, 0L, null);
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

	public Object getData() {
		return data;
	}

	public void setData(Object data) {
		this.data = data;
	}
}
