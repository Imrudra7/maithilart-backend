package in.maithilart.order.repository;

import in.maithilart.order.entity.OrderStatusHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface OrderStatusHistoryRepository extends JpaRepository<OrderStatusHistory, UUID> {

    boolean existsByOrderIdAndStatus(UUID orderId, String status);
}
