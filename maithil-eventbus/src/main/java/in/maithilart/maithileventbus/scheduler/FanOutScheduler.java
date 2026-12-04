package in.maithilart.maithileventbus.scheduler;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import in.maithilart.maithileventbus.service.FanOutService;

@Component
public class FanOutScheduler {

    private final FanOutService fanOutService;
    

    public FanOutScheduler(FanOutService fanOutService) {
		super();
		this.fanOutService = fanOutService;
	}


	@Scheduled(fixedDelay = 3000)  // har 3 second
    public void run() {
		System.out.println("🪭🪭🪭🪭🪭🪭🪭🪭🪭🪭🪭🪭🪭🪭🪭🪭🪭🪭🪭🪭🪭🪭🪭🪭🍃🍃🍃🌬️🌬️🌬️🌬️🌬️😮‍💨😮‍💨");
        fanOutService.fanOutPendingEvents();
    }
}
