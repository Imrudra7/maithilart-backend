package in.maithilart.order.controller;

import org.springframework.context.ApplicationContext;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import in.maithilart.common.batch.AbstractInternalBatchController;

@RestController
@RequestMapping("/order/api/internal/batch")
public class OrderInternalBatchController extends AbstractInternalBatchController {

	public OrderInternalBatchController(ApplicationContext applicationContext) {
		super(applicationContext);
	}
}
