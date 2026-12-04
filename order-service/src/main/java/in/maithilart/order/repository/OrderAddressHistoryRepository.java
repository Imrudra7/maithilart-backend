package in.maithilart.order.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import in.maithilart.order.entity.OrderAddressHistory;

public interface OrderAddressHistoryRepository extends JpaRepository<OrderAddressHistory, UUID> {

    List<OrderAddressHistory> findByOrderIdOrderByEffectiveFromDesc(UUID orderId);

    Optional<OrderAddressHistory> findByOrderIdAndEffectiveToIsNull(UUID orderId);
    
    
    List<OrderAddressHistory> findByOrderAddressIdOrderByEffectiveFromDesc(UUID orderAddressId);

}