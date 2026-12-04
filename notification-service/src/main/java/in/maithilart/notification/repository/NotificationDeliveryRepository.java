package in.maithilart.notification.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import in.maithilart.notification.dto.CountMetricResponse;
import in.maithilart.notification.entity.NotificationDelivery;

public interface NotificationDeliveryRepository extends JpaRepository<NotificationDelivery, UUID>, JpaSpecificationExecutor<NotificationDelivery> {

	@Query(value = """
			SELECT *
			FROM notification.notification_delivery
			WHERE status = 'PENDING'
			  AND next_retry_at <= :now
			ORDER BY created_at
			LIMIT :limit
			FOR UPDATE SKIP LOCKED
			""", nativeQuery = true)
	List<NotificationDelivery> pollPendingDeliveries(@Param("now") Instant now, @Param("limit") int limit);

	long countByStatus(String status);

	@Query("""
			SELECT new in.maithilart.notification.dto.CountMetricResponse(d.status, COUNT(d))
			FROM NotificationDelivery d
			GROUP BY d.status
			ORDER BY COUNT(d) DESC
			""")
	List<CountMetricResponse> countByStatusGroup();

	@Query("""
			SELECT d
			FROM NotificationDelivery d
			WHERE d.notificationId = :notificationId
			""")
	List<NotificationDelivery> findByNotificationId(@Param("notificationId") UUID notificationId);

	Optional<NotificationDelivery> findTopByProviderSuccessMessageIdOrderByCreatedAtDesc(
			String providerSuccessMessageId);

	List<NotificationDelivery> findByStatus(String status);

	@Query("""
			SELECT d
			FROM NotificationDelivery d
			WHERE d.status = 'IN_PROGRESS'
			  AND (d.lastAttemptedAt < :staleBefore OR (d.lastAttemptedAt IS NULL AND d.createdAt < :staleBefore))
			""")
	List<NotificationDelivery> findStuckInProgress(@Param("staleBefore") Instant staleBefore);

	@Modifying
	@Transactional
	@Query("DELETE FROM NotificationDelivery d WHERE d.status = 'SUCCESS' AND d.createdAt < :cutoff")
	int purgeSuccessfulBefore(@Param("cutoff") Instant cutoff);
}
