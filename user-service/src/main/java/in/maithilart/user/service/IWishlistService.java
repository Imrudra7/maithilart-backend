package in.maithilart.user.service;

import java.util.List;
import java.util.UUID;

import in.maithilart.user.dto.WishlistItemRequest;
import in.maithilart.user.dto.WishlistItemResponse;
import in.maithilart.user.dto.WishlistToggleResponse;

public interface IWishlistService {

    List<WishlistItemResponse> getWishlist(String userId);

    WishlistToggleResponse toggleWishlist(String userId, WishlistItemRequest request);

    List<WishlistItemResponse> removeFromWishlist(String userId, UUID productId);

    List<WishlistItemResponse> clearWishlist(String userId);
}
