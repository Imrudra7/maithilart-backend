package in.maithilart.product.repository;

import in.maithilart.product.dto.ProductVariantRequest;
import in.maithilart.product.entity.Product;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ProductRepository extends JpaRepository<Product, UUID> {

    // 1. Find by Category
    List<Product> findByCategoryId(UUID categoryId);

    // 2. Find by Merchant
    List<Product> findByMerchantId(UUID merchantId);

    // 3. Find Active Products
    List<Product> findByIsActiveTrue();

    // 4. 🔥 ADVANCED: Search inside JSONB Attributes
    // Example: Find all products where 'Brand' is 'Nike'
    // SQL: SELECT * FROM products WHERE attributes ->> 'brand' = 'Nike'
    @Query(value = "SELECT * FROM product.products WHERE attributes ->> :key = :value AND is_active = true", nativeQuery = true)
    List<Product> findByAttribute(@Param("key") String key, @Param("value") String value);
    
    // 5. Search by Name (Case Insensitive)
    List<Product> findByNameContainingIgnoreCase(String name);
    
 // 🔥 User ke liye (Sirf Active)
    @Query("SELECT p FROM Product p WHERE p.id = :id AND p.isActive = true")
    Optional<Product> findByIdAndActive(@Param("id") UUID id);
    
    Optional<Product> findBySlugAndIsActiveTrue(String slug);

    List<Product> findAllByIsActiveTrue();
}