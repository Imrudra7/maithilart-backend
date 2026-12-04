package in.maithilart.maithileventbus.controller;

import org.springframework.context.ApplicationContext;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import in.maithilart.common.batch.AbstractInternalBatchController;

@RestController
@RequestMapping("/eventbus/api/internal/batch")
public class EventbusInternalBatchController extends AbstractInternalBatchController {

	public EventbusInternalBatchController(ApplicationContext applicationContext) {
		super(applicationContext);
	}
}
