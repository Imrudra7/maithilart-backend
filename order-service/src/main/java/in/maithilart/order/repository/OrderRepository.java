package in.maithilart.order.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import in.maithilart.order.entity.Order;
import jakarta.persistence.LockModeType;

public interface OrderRepository extends JpaRepository<Order, UUID> {

    Optional<Order> findByIdAndUserId(UUID orderId, UUID userId);

    List<Order> findByUserIdOrderByCreatedAtDesc(UUID userId);
    
    
    List<Order> findByStatusOrderByCreatedAtDesc(String status);

    List<Order> findByUserIdAndStatusOrderByCreatedAtDesc(UUID userId, String status);

    List<Order> findByUserIdAndStatusInOrderByCreatedAtDesc(UUID userId, List<String> statuses);

    Boolean existsByIdAndUserId(UUID orderId, UUID userId);

	Optional<Order> findById(UUID orderId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT o FROM Order o WHERE o.id = :orderId")
	Optional<Order> findLockedById(@Param("orderId") UUID orderId);

}