package in.maithilart.cart.controller;

import org.springframework.context.ApplicationContext;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import in.maithilart.common.batch.AbstractInternalBatchController;

@RestController
@RequestMapping("/cart/api/internal/batch")
public class CartInternalBatchController extends AbstractInternalBatchController {

	public CartInternalBatchController(ApplicationContext applicationContext) {
		super(applicationContext);
	}
}
