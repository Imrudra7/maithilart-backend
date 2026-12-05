package in.maithilart.order.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import in.maithilart.order.entity.OrderAddress;

public interface OrderAddressRepository extends JpaRepository<OrderAddress, UUID> {

    Optional<OrderAddress> findByOrderId(UUID orderId);

    List<OrderAddress> findByOrderIdIn(List<UUID> orderIds);

}