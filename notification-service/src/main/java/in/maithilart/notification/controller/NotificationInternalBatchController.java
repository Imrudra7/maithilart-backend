package in.maithilart.notification.controller;

import org.springframework.context.ApplicationContext;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import in.maithilart.common.batch.AbstractInternalBatchController;

@RestController
@RequestMapping("/notification/api/internal/batch")
public class NotificationInternalBatchController extends AbstractInternalBatchController {

	public NotificationInternalBatchController(ApplicationContext applicationContext) {
		super(applicationContext);
	}
}
