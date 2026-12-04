package in.maithilart.maithileventbus.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import in.maithilart.maithileventbus.entity.CommunicatorSubscription;

public interface CommunicatorSubscriptionRepository extends JpaRepository<CommunicatorSubscription, UUID> {

    List<CommunicatorSubscription> findByEventTypeAndActive(String eventType, Boolean active);

    boolean existsBySubscriberNameAndEventType(String subscriberName, String eventType);

    Optional<CommunicatorSubscription> findBySubscriberNameAndEventType(String subscriberName, String eventType);
}