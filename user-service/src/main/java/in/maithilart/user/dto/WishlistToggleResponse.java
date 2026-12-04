package in.maithilart.user.dto;

import java.util.List;
import java.util.UUID;

public class WishlistToggleResponse {

    private boolean wishlisted;
    private UUID productId;
    private List<WishlistItemResponse> items;

    public WishlistToggleResponse() {
    }

    public WishlistToggleResponse(boolean wishlisted, UUID productId, List<WishlistItemResponse> items) {
        this.wishlisted = wishlisted;
        this.productId = productId;
        this.items = items;
    }

    public boolean isWishlisted() {
        return wishlisted;
    }

    public void setWishlisted(boolean wishlisted) {
        this.wishlisted = wishlisted;
    }

    public UUID getProductId() {
        return productId;
    }

    public void setProductId(UUID productId) {
        this.productId = productId;
    }

    public List<WishlistItemResponse> getItems() {
        return items;
    }

    public void setItems(List<WishlistItemResponse> items) {
        this.items = items;
    }
}
