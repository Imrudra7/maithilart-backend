package in.maithilart.cart.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import in.maithilart.cart.entity.CartItem;

@Repository
public interface CartItemRepository extends JpaRepository<CartItem, UUID> {

	List<CartItem> findByCartId(UUID cartId);
	
	List<CartItem> findByCartIdOrderByCreatedAtAsc(UUID cartId);
	
	Optional<CartItem> findByCartIdAndProductIdAndVariantId(UUID cartId, UUID productId, UUID variantId);

	@Query("SELECT ci FROM CartItem ci JOIN Cart c ON ci.cartId = c.cartId "
			+ "WHERE ci.cartItemId = :cartItemId AND c.userId = :userId AND c.status = :status")
	Optional<CartItem> findOwnedCartItem(@Param("cartItemId") UUID cartItemId, @Param("userId") UUID userId,
			@Param("status") String status);

	void deleteByCartId(UUID cartId);

	@Modifying
	@Query("DELETE FROM CartItem ci WHERE ci.cartId = :cartId AND ci.createdAt <= :cutoff")
	int deleteByCartIdBefore(@Param("cartId") UUID cartId, @Param("cutoff") Instant cutoff);

	void deleteByCartIdAndProductIdAndVariantId(UUID cartId, UUID productId, UUID variantId);

	Optional<CartItem> findByCartIdAndProductIdAndVariantIdOrderByCreatedAtAsc(UUID cartId, UUID productId,
			UUID variantId);
}