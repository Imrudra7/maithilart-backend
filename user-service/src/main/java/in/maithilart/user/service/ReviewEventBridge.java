package in.maithilart.user.service;

import in.maithilart.common.annotation.PublishMaithilEvent;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.user.dto.ReviewResponse;
import org.springframework.stereotype.Component;

@Component
public class ReviewEventBridge {

    @PublishMaithilEvent(
        eventType = MaithilConstants.PRODUCT_REVIEW_SUBMITTED,
        entityType = "REVIEW",
        entityIdField = "id"
    )
    public ReviewResponse publishReviewSubmitted(ReviewResponse review) {
        return review;
    }
}
