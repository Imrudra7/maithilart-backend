package in.maithilart.common.batch;

import java.util.List;

import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import in.maithilart.common.dto.MaithilResponse;

/**
 * Shared base controller for microservice internal batch endpoints.
 * Subclasses only need {@code @RestController} and {@code @RequestMapping("/<service>/api/internal/batch")}.
 */
public abstract class AbstractInternalBatchController {

	private final MaithilBatchJobDispatcher dispatcher;

	protected AbstractInternalBatchController(ApplicationContext applicationContext) {
		this.dispatcher = new MaithilBatchJobDispatcher(applicationContext);
	}

	@GetMapping("/beans")
	public ResponseEntity<MaithilResponse<List<BatchBeanDescriptor>>> listBeans() {
		List<BatchBeanDescriptor> beans = dispatcher.listAvailableBeans();
		return ResponseEntity.ok(
				MaithilResponse.success("BATCH_BEANS_FETCHED", "Available batch beans fetched", beans));
	}

	@PostMapping("/execute")
	public ResponseEntity<MaithilResponse<BatchBeanExecutionResponse>> executeBean(
			@RequestBody BatchBeanExecutionRequest request) {
		BatchBeanExecutionResponse response = dispatcher.execute(request);
		if (!response.isSuccess()) {
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
					.body(MaithilResponse.success("BATCH_BEAN_FAILED", response.getMessage(), response));
		}
		return ResponseEntity.ok(
				MaithilResponse.success("BATCH_BEAN_EXECUTED", response.getMessage(), response));
	}
}
