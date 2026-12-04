package in.maithilart.maithileventbus.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import in.maithilart.maithileventbus.entity.CommunicatorEvent;
import in.maithilart.maithileventbus.entity.CommunicatorSubscription;
import in.maithilart.maithileventbus.repository.CommunicatorDeliveryRepository;
import in.maithilart.maithileventbus.repository.CommunicatorEventRepository;
import in.maithilart.maithileventbus.repository.CommunicatorSubscriptionRepository;

@Service
public class FanOutService {

    private static final Logger log = LoggerFactory.getLogger(FanOutService.class);

    private final CommunicatorEventRepository eventRepo;
    private final CommunicatorSubscriptionRepository subscriptionRepo;
    private final CommunicatorDeliveryRepository deliveryRepo;

    public FanOutService(
            CommunicatorEventRepository eventRepo,
            CommunicatorSubscriptionRepository subscriptionRepo,
            CommunicatorDeliveryRepository deliveryRepo) {
        this.eventRepo = eventRepo;
        this.subscriptionRepo = subscriptionRepo;
        this.deliveryRepo = deliveryRepo;
    }

    @Transactional
    public void fanOutPendingEvents() {
        List<CommunicatorEvent> events = eventRepo.findPendingDispatchEvents(50);
        if (events == null || events.isEmpty()) {
            return;
        }

        log.info("Fanning out {} pending communicator events", events.size());
        for (CommunicatorEvent event : events) {
            List<CommunicatorSubscription> subs =
                    subscriptionRepo.findByEventTypeAndActive(event.getEventType(), true);

            if (subs != null && !subs.isEmpty()) {
                for (CommunicatorSubscription sub : subs) {
                    createDeliveryIfAbsent(event, sub);
                }
            } else {
                log.debug("No active subscribers for eventType={}", event.getEventType());
            }

            event.setStatus("DISPATCHED");
            eventRepo.save(event);
        }
    }

    private void createDeliveryIfAbsent(CommunicatorEvent event, CommunicatorSubscription sub) {
        Instant now = Instant.now();
        deliveryRepo.insertIfAbsent(UUID.randomUUID(), event.getEventId(), sub.getSubscriptionId(),
                "PENDING", 0, 5, now, now);
    }
}
