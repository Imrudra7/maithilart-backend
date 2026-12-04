package in.maithilart.product.repository;

import in.maithilart.product.entity.Merchant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface MerchantRepository extends JpaRepository<Merchant, UUID> {
    
    // Login ya Code check ke liye
    Optional<Merchant> findByMerchantCode(String merchantCode);
    
    boolean existsByMerchantCode(String merchantCode);
}