package in.maithilart.notification.repository;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import in.maithilart.notification.dto.CountMetricResponse;
import in.maithilart.notification.entity.Notification;

public interface NotificationRepository extends JpaRepository<Notification, UUID>, JpaSpecificationExecutor<Notification> {

	long countByNotificationStatus(String notificationStatus);

	long countByChannel(String channel);

	@Query("""
			SELECT new in.maithilart.notification.dto.CountMetricResponse(n.notificationStatus, COUNT(n))
			FROM Notification n
			GROUP BY n.notificationStatus
			ORDER BY COUNT(n) DESC
			""")
	java.util.List<CountMetricResponse> countByStatusGroup();

	@Query("""
			SELECT new in.maithilart.notification.dto.CountMetricResponse(n.channel, COUNT(n))
			FROM Notification n
			GROUP BY n.channel
			ORDER BY COUNT(n) DESC
			""")
	java.util.List<CountMetricResponse> countByChannelGroup();

	@Modifying
	@Transactional
	@Query("DELETE FROM Notification n WHERE n.notificationStatus IN ('PROCESSED', 'SENT') AND n.createdAt < :cutoff AND NOT EXISTS (SELECT 1 FROM NotificationDelivery d WHERE d.notificationId = n.notificationId)")
	int purgeOrphanProcessedBefore(@Param("cutoff") Instant cutoff);

}
