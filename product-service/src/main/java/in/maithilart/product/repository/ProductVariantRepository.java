package in.maithilart.product.repository;

import in.maithilart.product.entity.ProductVariant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface ProductVariantRepository extends JpaRepository<ProductVariant, UUID> {
    
    // Barcode Scan hone par ye kaam aayega
    Optional<ProductVariant> findBySkuCode(String skuCode);
}