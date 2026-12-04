package in.maithilart.user.controller;

import org.springframework.context.ApplicationContext;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import in.maithilart.common.batch.AbstractInternalBatchController;

@RestController
@RequestMapping("/user/api/internal/batch")
public class UserInternalBatchController extends AbstractInternalBatchController {

	public UserInternalBatchController(ApplicationContext applicationContext) {
		super(applicationContext);
	}
}
