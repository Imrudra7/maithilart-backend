package in.maithilart.inventory.controller;

import org.springframework.context.ApplicationContext;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import in.maithilart.common.batch.AbstractInternalBatchController;

@RestController
@RequestMapping("/inventory/api/internal/batch")
public class InventoryInternalBatchController extends AbstractInternalBatchController {

	public InventoryInternalBatchController(ApplicationContext applicationContext) {
		super(applicationContext);
	}
}
