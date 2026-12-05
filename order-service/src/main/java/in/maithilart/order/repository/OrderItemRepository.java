package in.maithilart.order.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import in.maithilart.order.entity.OrderItem;

public interface OrderItemRepository extends JpaRepository<OrderItem, UUID> {

    List<OrderItem> findByOrderIdOrderByCreatedAtAsc(UUID orderId);

    List<OrderItem> findByOrderIdInOrderByCreatedAtAsc(List<UUID> orderIds);

    Long countByOrderId(UUID orderId);

	List<OrderItem> findByOrderId(UUID orderId);
}