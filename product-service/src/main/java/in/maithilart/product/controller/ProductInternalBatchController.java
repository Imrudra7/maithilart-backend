package in.maithilart.product.controller;

import org.springframework.context.ApplicationContext;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import in.maithilart.common.batch.AbstractInternalBatchController;

@RestController
@RequestMapping("/product/api/internal/batch")
public class ProductInternalBatchController extends AbstractInternalBatchController {

	public ProductInternalBatchController(ApplicationContext applicationContext) {
		super(applicationContext);
	}
}
