package in.maithilart.maithileventbus.scheduler;

import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import in.maithilart.common.event.wakeup.MaithilEventPublishWakeupEvent;
import in.maithilart.maithileventbus.service.FanOutService;

@Component
public class FanOutScheduler {

    private final FanOutService fanOutService;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public FanOutScheduler(FanOutService fanOutService) {
        this.fanOutService = fanOutService;
    }

    @EventListener
    public void onWakeup(MaithilEventPublishWakeupEvent ignored) {
        run();
    }

    @Scheduled(fixedDelay = 30000)
    public void run() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        try {
            fanOutService.fanOutPendingEvents();
        } finally {
            running.set(false);
        }
    }
}
