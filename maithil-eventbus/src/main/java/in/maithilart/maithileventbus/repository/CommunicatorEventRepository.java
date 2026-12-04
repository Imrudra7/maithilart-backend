package in.maithilart.maithileventbus.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import in.maithilart.maithileventbus.dto.CountMetricResponse;
import in.maithilart.maithileventbus.entity.CommunicatorEvent;

public interface CommunicatorEventRepository extends JpaRepository<CommunicatorEvent, UUID>, JpaSpecificationExecutor<CommunicatorEvent> {

    @Query(value = """
        SELECT * FROM communicator.event
        WHERE status = 'PENDING_DISPATCH'
        ORDER BY created_at ASC
        LIMIT :batchSize
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    List<CommunicatorEvent> findPendingDispatchEvents(@Param("batchSize") int batchSize);

    boolean existsByIdempotencyKey(String idempotencyKey);

    long countByStatus(String status);

    @Query("""
        select new in.maithilart.maithileventbus.dto.CountMetricResponse(e.status, count(e))
        from CommunicatorEvent e
        group by e.status
        order by count(e) desc
        """)
    List<CountMetricResponse> countByEventStatus();

    @Query("""
        select new in.maithilart.maithileventbus.dto.CountMetricResponse(e.eventType, count(e))
        from CommunicatorEvent e
        group by e.eventType
        order by count(e) desc
        """)
    List<CountMetricResponse> countByEventType();

    @Query("""
        select new in.maithilart.maithileventbus.dto.CountMetricResponse(e.publisher, count(e))
        from CommunicatorEvent e
        group by e.publisher
        order by count(e) desc
        """)
    List<CountMetricResponse> countByPublisher();

    @Modifying
    @Transactional
    @Query("DELETE FROM CommunicatorEvent e WHERE e.status IN ('PROCESSED', 'DISPATCHED', 'COMPLETED') AND e.createdAt < :cutoff AND NOT EXISTS (SELECT 1 FROM CommunicatorDelivery d WHERE d.event = e)")
    int purgeCompletedEventsWithoutDeliveries(@Param("cutoff") Instant cutoff);
}
