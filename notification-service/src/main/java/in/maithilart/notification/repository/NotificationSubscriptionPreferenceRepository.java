package in.maithilart.notification.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import in.maithilart.notification.entity.NotificationSubscriptionPreference;

public interface NotificationSubscriptionPreferenceRepository
        extends JpaRepository<NotificationSubscriptionPreference, UUID> {

    Optional<NotificationSubscriptionPreference> findByUserId(UUID userId);

    Optional<NotificationSubscriptionPreference> findByEmailIgnoreCase(String email);

    Optional<NotificationSubscriptionPreference> findByUnsubscribeToken(String unsubscribeToken);
}
