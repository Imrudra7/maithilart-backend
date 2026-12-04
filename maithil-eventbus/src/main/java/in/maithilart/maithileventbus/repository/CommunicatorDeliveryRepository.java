package in.maithilart.maithileventbus.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import in.maithilart.maithileventbus.dto.CountMetricResponse;
import in.maithilart.maithileventbus.entity.CommunicatorDelivery;

public interface CommunicatorDeliveryRepository extends JpaRepository<CommunicatorDelivery, UUID>, JpaSpecificationExecutor<CommunicatorDelivery> {

	@Modifying
	@Query(value = """
			INSERT INTO communicator.delivery (
				delivery_id,
				event_id,
				subscription_id,
				status,
				attempt_count,
				max_retry,
				next_retry_at,
				created_at
			)
			VALUES (
				:deliveryId,
				:eventId,
				:subscriptionId,
				:status,
				:attemptCount,
				:maxRetry,
				:nextRetryAt,
				:createdAt
			)
			ON CONFLICT (event_id, subscription_id) DO NOTHING
			""", nativeQuery = true)
	int insertIfAbsent(@Param("deliveryId") UUID deliveryId, @Param("eventId") UUID eventId,
			@Param("subscriptionId") UUID subscriptionId, @Param("status") String status,
			@Param("attemptCount") Integer attemptCount, @Param("maxRetry") Integer maxRetry,
			@Param("nextRetryAt") Instant nextRetryAt, @Param("createdAt") Instant createdAt);

	@Query(value = """
			SELECT d.* FROM communicator.delivery d
			JOIN communicator.subscription s ON d.subscription_id = s.subscription_id
			WHERE s.subscriber_name = :subscriberName
			  AND d.status = 'PENDING'
			  AND d.next_retry_at <= now()
			ORDER BY d.created_at ASC
			LIMIT :batchSize
			FOR UPDATE SKIP LOCKED
			""", nativeQuery = true)
	List<CommunicatorDelivery> findPendingForSubscriber(@Param("subscriberName") String subscriberName,
			@Param("batchSize") int batchSize);

	@Query(value = """
			SELECT d.* FROM communicator.delivery d
			WHERE d.status = 'IN_PROGRESS'
			  AND d.last_attempted_at < :staleThreshold
			""", nativeQuery = true)
	List<CommunicatorDelivery> findStuckInProgressDeliveries(@Param("staleThreshold") Instant staleThreshold);

	List<CommunicatorDelivery> findByEventEventId(UUID eventId);

	long countByStatus(String status);

	@Query("""
			select new in.maithilart.maithileventbus.dto.CountMetricResponse(d.status, count(d))
			from CommunicatorDelivery d
			group by d.status
			order by count(d) desc
			""")
	List<CountMetricResponse> countByDeliveryStatus();

	@Query("""
			select new in.maithilart.maithileventbus.dto.CountMetricResponse(d.subscription.subscriberName, count(d))
			from CommunicatorDelivery d
			where d.status = 'DEAD_LETTER'
			group by d.subscription.subscriberName
			order by count(d) desc
			""")
	List<CountMetricResponse> countDeadLettersBySubscriber();

	List<CommunicatorDelivery> findByStatus(String status);

	@Modifying
	@Transactional
	@Query("DELETE FROM CommunicatorDelivery d WHERE d.status = 'SUCCESS' AND d.createdAt < :cutoff")
	int purgeSuccessfulBefore(@Param("cutoff") Instant cutoff);
}
