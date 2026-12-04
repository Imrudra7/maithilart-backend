package in.maithilart.user.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.common.security.MaithilPrincipal;
import in.maithilart.user.dto.WishlistItemRequest;
import in.maithilart.user.dto.WishlistItemResponse;
import in.maithilart.user.dto.WishlistToggleResponse;
import in.maithilart.user.service.IWishlistService;
import in.maithilart.user.utils.UserCurrentUserProvider;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/user/api/wishlist")
public class WishlistController {

    private final IWishlistService wishlistService;
    private final UserCurrentUserProvider currentUserProvider;

    public WishlistController(IWishlistService wishlistService, UserCurrentUserProvider currentUserProvider) {
        this.wishlistService = wishlistService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public ResponseEntity<MaithilResponse<List<WishlistItemResponse>>> getWishlist() {
        MaithilPrincipal principal = currentUserProvider.getCurrentUser();
        List<WishlistItemResponse> items = wishlistService.getWishlist(principal.getUserId());
        return ResponseEntity.ok(MaithilResponse.success("WISHLIST_FETCHED", "Wishlist fetched successfully", items));
    }

    @PostMapping("/toggle")
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public ResponseEntity<MaithilResponse<WishlistToggleResponse>> toggleWishlist(
            @Valid @RequestBody WishlistItemRequest request) {
        MaithilPrincipal principal = currentUserProvider.getCurrentUser();
        WishlistToggleResponse result = wishlistService.toggleWishlist(principal.getUserId(), request);
        String msg = result.isWishlisted() ? "Saved to wishlist" : "Removed from wishlist";
        return ResponseEntity.ok(MaithilResponse.success("WISHLIST_UPDATED", msg, result));
    }

    @DeleteMapping("/{productId}")
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public ResponseEntity<MaithilResponse<List<WishlistItemResponse>>> removeItem(@PathVariable UUID productId) {
        MaithilPrincipal principal = currentUserProvider.getCurrentUser();
        List<WishlistItemResponse> items = wishlistService.removeFromWishlist(principal.getUserId(), productId);
        return ResponseEntity.ok(MaithilResponse.success("WISHLIST_ITEM_REMOVED", "Item removed from wishlist", items));
    }

    @DeleteMapping
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public ResponseEntity<MaithilResponse<List<WishlistItemResponse>>> clearWishlist() {
        MaithilPrincipal principal = currentUserProvider.getCurrentUser();
        List<WishlistItemResponse> items = wishlistService.clearWishlist(principal.getUserId());
        return ResponseEntity.ok(MaithilResponse.success("WISHLIST_CLEARED", "Wishlist cleared", items));
    }
}
