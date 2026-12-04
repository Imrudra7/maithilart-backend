package in.maithilart.payment.controller;

import org.springframework.context.ApplicationContext;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import in.maithilart.common.batch.AbstractInternalBatchController;

@RestController
@RequestMapping("/payment/api/internal/batch")
public class PaymentInternalBatchController extends AbstractInternalBatchController {

	public PaymentInternalBatchController(ApplicationContext applicationContext) {
		super(applicationContext);
	}
}
