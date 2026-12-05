package in.maithilart.inventory.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import in.maithilart.inventory.entity.StockMovement;

public interface StockMovementRepository extends JpaRepository<StockMovement, UUID>, JpaSpecificationExecutor<StockMovement> {

    boolean existsByOrderIdAndMovementType(UUID orderId, String movementType);
}
