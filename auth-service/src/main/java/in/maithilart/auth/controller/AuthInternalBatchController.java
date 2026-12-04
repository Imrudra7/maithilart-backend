package in.maithilart.auth.controller;

import org.springframework.context.ApplicationContext;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import in.maithilart.common.batch.AbstractInternalBatchController;

@RestController
@RequestMapping("/auth/api/internal/batch")
public class AuthInternalBatchController extends AbstractInternalBatchController {

	public AuthInternalBatchController(ApplicationContext applicationContext) {
		super(applicationContext);
	}
}
