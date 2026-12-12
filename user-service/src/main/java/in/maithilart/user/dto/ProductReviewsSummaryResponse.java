package in.maithilart.user.dto;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public class ProductReviewsSummaryResponse {

    private UUID productId;
    private double averageRating;
    private long totalReviews;
    private Map<Integer, Long> ratingBreakdown;
    private List<ReviewResponse> reviews;
    private int page;
    private int totalPages;

    public UUID getProductId() { return productId; }
    public void setProductId(UUID productId) { this.productId = productId; }

    public double getAverageRating() { return averageRating; }
    public void setAverageRating(double averageRating) { this.averageRating = averageRating; }

    public long getTotalReviews() { return totalReviews; }
    public void setTotalReviews(long totalReviews) { this.totalReviews = totalReviews; }

    public Map<Integer, Long> getRatingBreakdown() { return ratingBreakdown; }
    public void setRatingBreakdown(Map<Integer, Long> ratingBreakdown) { this.ratingBreakdown = ratingBreakdown; }

    public List<ReviewResponse> getReviews() { return reviews; }
    public void setReviews(List<ReviewResponse> reviews) { this.reviews = reviews; }

    public int getPage() { return page; }
    public void setPage(int page) { this.page = page; }

    public int getTotalPages() { return totalPages; }
    public void setTotalPages(int totalPages) { this.totalPages = totalPages; }
}
