package in.maithilart.notification.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import in.maithilart.notification.entity.NotificationRecipient;

public interface NotificationRecipientRepository
        extends JpaRepository<NotificationRecipient, UUID> {

	List<NotificationRecipient> findByNotificationId(UUID notificationId);

	Page<NotificationRecipient> findByRecipientInOrderByCreatedAtDesc(Collection<String> recipients, Pageable pageable);
}