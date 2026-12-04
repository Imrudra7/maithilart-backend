package in.maithilart.notification.repository.channel;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import in.maithilart.notification.entity.channel.PushNotification;

public interface PushNotificationRepository extends JpaRepository<PushNotification, UUID> {
}