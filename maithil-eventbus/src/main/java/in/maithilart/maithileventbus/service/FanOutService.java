package in.maithilart.maithileventbus.service;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import in.maithilart.common.event.wakeup.MaithilEventWakeupPublisher;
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
    private final Executor dbReadExecutor;
    @Autowired(required = false)
    private MaithilEventWakeupPublisher wakeupPublisher;

    public FanOutService(
            CommunicatorEventRepository eventRepo,
            CommunicatorSubscriptionRepository subscriptionRepo,
            CommunicatorDeliveryRepository deliveryRepo) {
        this(eventRepo, subscriptionRepo, deliveryRepo, Runnable::run);
    }

    @Autowired
    public FanOutService(
            CommunicatorEventRepository eventRepo,
            CommunicatorSubscriptionRepository subscriptionRepo,
            CommunicatorDeliveryRepository deliveryRepo,
            @Qualifier("maithilDbReadExecutor") Executor dbReadExecutor) {
        this.eventRepo = eventRepo;
        this.subscriptionRepo = subscriptionRepo;
        this.deliveryRepo = deliveryRepo;
        this.dbReadExecutor = dbReadExecutor != null ? dbReadExecutor : Runnable::run;
    }

    @Transactional
    public void fanOutPendingEvents() {
        List<CommunicatorEvent> events = eventRepo.findPendingDispatchEvents(50);
        if (events == null || events.isEmpty()) {
            return;
        }

        // Deduplicate & prefetch active subscriptions once per distinct eventType concurrently
        List<String> distinctTypes = events.stream()
                .map(CommunicatorEvent::getEventType)
                .filter(t -> t != null && !t.isBlank())
                .distinct()
                .toList();
        Map<String, List<CommunicatorSubscription>> subsByType = prefetchSubscriptions(distinctTypes);

        log.info("Fanning out {} pending communicator events ({} distinct event types)",
                events.size(), distinctTypes.size());
        for (CommunicatorEvent event : events) {
            List<CommunicatorSubscription> subs = subsByType.get(event.getEventType());

            if (subs != null && !subs.isEmpty()) {
                for (CommunicatorSubscription sub : subs) {
                    createDeliveryIfAbsent(event, sub);
                }
            } else {
                log.debug("No active subscribers for eventType={}", event.getEventType());
            }

            event.setStatus("DISPATCHED");
        }
        eventRepo.saveAll(events);
        if (wakeupPublisher != null) {
            wakeupPublisher.notifyDeliveryReady("ALL");
        }
    }

    private Map<String, List<CommunicatorSubscription>> prefetchSubscriptions(List<String> distinctTypes) {
        Map<String, List<CommunicatorSubscription>> result = new HashMap<>();
        if (distinctTypes.size() <= 1) {
            for (String type : distinctTypes) {
                result.put(type, subscriptionRepo.findByEventTypeAndActive(type, true));
            }
            return result;
        }
        Map<String, CompletableFuture<List<CommunicatorSubscription>>> futures = new HashMap<>();
        for (String type : distinctTypes) {
            futures.put(type, CompletableFuture.supplyAsync(
                    () -> subscriptionRepo.findByEventTypeAndActive(type, true), dbReadExecutor));
        }
        CompletableFuture.allOf(futures.values().toArray(CompletableFuture[]::new)).join();
        for (Map.Entry<String, CompletableFuture<List<CommunicatorSubscription>>> entry : futures.entrySet()) {
            result.put(entry.getKey(), entry.getValue().join());
        }
        return result;
    }

    private void createDeliveryIfAbsent(CommunicatorEvent event, CommunicatorSubscription sub) {
        Instant now = Instant.now();
        deliveryRepo.insertIfAbsent(UUID.randomUUID(), event.getEventId(), sub.getSubscriptionId(),
                "PENDING", 0, 5, now, now);
    }
}
