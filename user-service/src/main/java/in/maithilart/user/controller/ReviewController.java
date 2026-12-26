package in.maithilart.user.controller;

import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.common.annotation.Idempotent;
import in.maithilart.common.security.MaithilPrincipal;
import in.maithilart.user.dto.ProductReviewsSummaryResponse;
import in.maithilart.user.dto.ReviewRequest;
import in.maithilart.user.dto.ReviewResponse;
import in.maithilart.user.service.ProductReviewService;
import in.maithilart.user.utils.UserCurrentUserProvider;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
public class ReviewController {

    private final ProductReviewService reviewService;
    private final UserCurrentUserProvider currentUserProvider;

    public ReviewController(ProductReviewService reviewService, UserCurrentUserProvider currentUserProvider) {
        this.reviewService = reviewService;
        this.currentUserProvider = currentUserProvider;
    }

    /**
     * Public endpoint — guests & logged-in shoppers can view product reviews & rating breakdown.
     */
    @GetMapping("/user/api/public/reviews/product/{productId}")
    public ResponseEntity<MaithilResponse<ProductReviewsSummaryResponse>> getProductReviews(
            @PathVariable UUID productId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        ProductReviewsSummaryResponse summary = reviewService.getProductReviews(productId, page, size);
        return ResponseEntity.ok(MaithilResponse.success("REVIEWS_FETCHED", "Reviews fetched successfully", summary));
    }

    @PostMapping("/user/api/reviews")
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    @Idempotent(ttlMinutes = 10)
    public ResponseEntity<MaithilResponse<ReviewResponse>> submitReview(@Valid @RequestBody ReviewRequest request) {
        MaithilPrincipal principal = currentUserProvider.getCurrentUser();
        ReviewResponse saved = reviewService.submitReview(principal, request);
        return ResponseEntity.ok(MaithilResponse.success("REVIEW_SAVED", "Thank you for your review!", saved));
    }

    @GetMapping("/user/api/reviews/my")
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public ResponseEntity<MaithilResponse<List<ReviewResponse>>> getMyReviews() {
        MaithilPrincipal principal = currentUserProvider.getCurrentUser();
        List<ReviewResponse> reviews = reviewService.getMyReviews(UUID.fromString(principal.getUserId()));
        return ResponseEntity.ok(MaithilResponse.success("MY_REVIEWS_FETCHED", "Reviews fetched successfully", reviews));
    }

    @GetMapping("/user/api/reviews/admin")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<MaithilResponse<org.springframework.data.domain.Page<ReviewResponse>>> getAdminReviews(
            @RequestParam(required = false) Integer rating,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var results = reviewService.getAllReviewsForAdmin(rating, page, size);
        return ResponseEntity.ok(MaithilResponse.success("ADMIN_REVIEWS_FETCHED", "Admin reviews fetched", results));
    }

    @DeleteMapping("/user/api/reviews/{reviewId}")
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public ResponseEntity<MaithilResponse<Void>> deleteReview(
            @PathVariable UUID reviewId,
            Authentication authentication) {
        MaithilPrincipal principal = currentUserProvider.getCurrentUser();
        boolean isAdmin = authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        reviewService.deleteReview(principal, reviewId, isAdmin);
        return ResponseEntity.ok(MaithilResponse.success("REVIEW_DELETED", "Review deleted successfully", null));
    }
}
