package in.maithilart.user.service;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.exception.MaithilException;
import in.maithilart.common.security.MaithilPrincipal;
import in.maithilart.user.dto.ProductReviewsSummaryResponse;
import in.maithilart.user.dto.ReviewRequest;
import in.maithilart.user.dto.ReviewResponse;
import in.maithilart.user.entity.ProductReview;
import in.maithilart.user.repository.ProductReviewRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ProductReviewService {

    private final ProductReviewRepository reviewRepository;
    private final ReviewEventBridge reviewEventBridge;

    public ProductReviewService(ProductReviewRepository reviewRepository, ReviewEventBridge reviewEventBridge) {
        this.reviewRepository = reviewRepository;
        this.reviewEventBridge = reviewEventBridge;
    }

    @Transactional
    public ReviewResponse submitReview(MaithilPrincipal principal, ReviewRequest request) {
        UUID userId = UUID.fromString(principal.getUserId());
        String reviewerName = (principal.getFullName() != null && !principal.getFullName().isBlank())
                ? principal.getFullName().trim()
                : (principal.getEmail() != null ? principal.getEmail().split("@")[0] : "MaithilHaat Collector");

        ProductReview entity = reviewRepository.findByUserIdAndProductId(userId, request.getProductId())
                .orElseGet(ProductReview::new);

        entity.setUserId(userId);
        entity.setProductId(request.getProductId());
        if (request.getProductSlug() != null && !request.getProductSlug().isBlank()) {
            entity.setProductSlug(request.getProductSlug().trim());
        }
        if (request.getProductName() != null && !request.getProductName().isBlank()) {
            entity.setProductName(request.getProductName().trim());
        }
        entity.setReviewerName(reviewerName);
        entity.setRating(request.getRating());
        entity.setTitle(request.getTitle() != null ? request.getTitle().trim() : null);
        entity.setComment(request.getComment() != null ? request.getComment().trim() : null);

        ProductReview saved = reviewRepository.save(entity);
        ReviewResponse response = toResponse(saved);

        // Async event-driven notification/analytics publish via maithil-eventbus outbox
        reviewEventBridge.publishReviewSubmitted(response);
        return response;
    }

    @Transactional(readOnly = true)
    public ProductReviewsSummaryResponse getProductReviews(UUID productId, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 50);

        Page<ProductReview> reviewPage = reviewRepository.findByProductIdOrderByUpdatedAtDesc(
                productId, PageRequest.of(safePage, safeSize));

        Map<Integer, Long> breakdown = new LinkedHashMap<>();
        for (int star = 5; star >= 1; star--) {
            breakdown.put(star, 0L);
        }

        long total = 0L;
        long weightedSum = 0L;
        for (Object[] row : reviewRepository.countRatingBreakdown(productId)) {
            int star = ((Number) row[0]).intValue();
            long count = ((Number) row[1]).longValue();
            if (star >= 1 && star <= 5) {
                breakdown.put(star, count);
                total += count;
                weightedSum += (long) star * count;
            }
        }

        double avg = total > 0 ? Math.round(((double) weightedSum / total) * 10.0) / 10.0 : 0.0;

        ProductReviewsSummaryResponse summary = new ProductReviewsSummaryResponse();
        summary.setProductId(productId);
        summary.setAverageRating(avg);
        summary.setTotalReviews(total);
        summary.setRatingBreakdown(breakdown);
        summary.setReviews(reviewPage.getContent().stream().map(this::toResponse).toList());
        summary.setPage(reviewPage.getNumber());
        summary.setTotalPages(reviewPage.getTotalPages());
        return summary;
    }

    @Transactional(readOnly = true)
    public List<ReviewResponse> getMyReviews(UUID userId) {
        return reviewRepository.findByUserIdOrderByUpdatedAtDesc(userId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public Page<ReviewResponse> getAllReviewsForAdmin(Integer rating, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        PageRequest pageable = PageRequest.of(safePage, safeSize);
        Page<ProductReview> results = (rating != null && rating >= 1 && rating <= 5)
                ? reviewRepository.findByRatingOrderByUpdatedAtDesc(rating, pageable)
                : reviewRepository.findAllByOrderByUpdatedAtDesc(pageable);
        return results.map(this::toResponse);
    }

    @Transactional
    public void deleteReview(MaithilPrincipal principal, UUID reviewId, boolean isAdmin) {
        ProductReview review = reviewRepository.findById(reviewId)
                .orElseThrow(() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND, "Review not found"));

        UUID userId = UUID.fromString(principal.getUserId());
        if (!isAdmin && !review.getUserId().equals(userId)) {
            throw new MaithilException("FORBIDDEN", "You can only delete your own review");
        }
        reviewRepository.delete(review);
    }

    private ReviewResponse toResponse(ProductReview entity) {
        ReviewResponse res = new ReviewResponse();
        res.setId(entity.getId());
        res.setUserId(entity.getUserId());
        res.setProductId(entity.getProductId());
        res.setProductSlug(entity.getProductSlug());
        res.setProductName(entity.getProductName());
        res.setReviewerName(entity.getReviewerName());
        res.setRating(entity.getRating());
        res.setTitle(entity.getTitle());
        res.setComment(entity.getComment());
        res.setCreatedAt(entity.getCreatedAt());
        res.setUpdatedAt(entity.getUpdatedAt());
        return res;
    }
}
