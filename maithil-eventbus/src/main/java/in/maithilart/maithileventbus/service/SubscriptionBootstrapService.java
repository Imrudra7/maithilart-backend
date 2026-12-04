package in.maithilart.maithileventbus.service;

import java.time.Instant;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import in.maithilart.maithileventbus.config.SubscriptionProperties;
import in.maithilart.maithileventbus.entity.CommunicatorSubscription;
import in.maithilart.maithileventbus.repository.CommunicatorSubscriptionRepository;

@Service
public class SubscriptionBootstrapService {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionBootstrapService.class);

    private final SubscriptionProperties properties;
    private final CommunicatorSubscriptionRepository repository;

    public SubscriptionBootstrapService(
            SubscriptionProperties properties,
            CommunicatorSubscriptionRepository repository) {
        this.properties = properties;
        this.repository = repository;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void bootstrapSubscriptions() {
        log.info("Synchronizing EventBus subscriptions for {} subscribers...", properties.getSubscribers().size());

        properties.getSubscribers().forEach((subscriberName, config) -> {
            if (config.getEvents() == null) {
                return;
            }
            boolean desiredActive = config.getActive() == null || config.getActive();
            config.getEvents().forEach(rawEvent -> {
                if (rawEvent == null || rawEvent.isBlank()) {
                    return;
                }
                String eventType = rawEvent.trim();
                repository.findBySubscriberNameAndEventType(subscriberName, eventType)
                        .ifPresentOrElse(existing -> {
                            if (!Boolean.valueOf(desiredActive).equals(existing.getActive())) {
                                existing.setActive(desiredActive);
                                repository.save(existing);
                            }
                        }, () -> {
                            CommunicatorSubscription subscription = new CommunicatorSubscription();
                            subscription.setSubscriptionId(UUID.randomUUID());
                            subscription.setSubscriberName(subscriberName);
                            subscription.setEventType(eventType);
                            subscription.setActive(desiredActive);
                            subscription.setCreatedAt(Instant.now());
                            repository.save(subscription);
                        });
            });
        });

        log.info("EventBus subscriptions synchronized (total={}).", repository.count());
    }
}
