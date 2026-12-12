package in.maithilart.user.repository;

import in.maithilart.user.entity.ProductReview;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductReviewRepository extends JpaRepository<ProductReview, UUID> {

    Optional<ProductReview> findByUserIdAndProductId(UUID userId, UUID productId);

    Page<ProductReview> findByProductIdOrderByUpdatedAtDesc(UUID productId, Pageable pageable);

    List<ProductReview> findByUserIdOrderByUpdatedAtDesc(UUID userId);

    Page<ProductReview> findAllByOrderByUpdatedAtDesc(Pageable pageable);

    Page<ProductReview> findByRatingOrderByUpdatedAtDesc(int rating, Pageable pageable);

    @Query("select r.rating, count(r) from ProductReview r where r.productId = :productId group by r.rating")
    List<Object[]> countRatingBreakdown(@Param("productId") UUID productId);
}
