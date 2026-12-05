package in.maithilart.user.service.implementation;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import in.maithilart.common.annotation.TrackExecutionTime;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import in.maithilart.user.dto.WishlistItemRequest;
import in.maithilart.user.dto.WishlistItemResponse;
import in.maithilart.user.dto.WishlistToggleResponse;
import in.maithilart.user.entity.WishlistItem;
import in.maithilart.user.repository.WishlistRepository;
import in.maithilart.user.service.IWishlistService;

@Service
public class WishlistService implements IWishlistService {

    private static final Logger log = LoggerFactory.getLogger(WishlistService.class);

    private final WishlistRepository wishlistRepository;

    @PersistenceContext
    private EntityManager entityManager;

    public WishlistService(WishlistRepository wishlistRepository) {
        this.wishlistRepository = wishlistRepository;
    }

    private void acquireUserWishlistLock(UUID userId) {
        if (entityManager == null || userId == null) {
            return;
        }
        try {
            entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtext(:lockKey))")
                    .setParameter("lockKey", "wishlist:" + userId)
                    .getSingleResult();
        } catch (Exception ex) {
            log.debug("Advisory wishlist lock skipped: {}", ex.getMessage());
        }
    }

    @Override
    @TrackExecutionTime(warnIfGreaterThan = 15)
    public List<WishlistItemResponse> getWishlist(String userId) {
        UUID uid = UUID.fromString(userId);
        return wishlistRepository.findByUserIdOrderByCreatedAtDesc(uid)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional
    @TrackExecutionTime(warnIfGreaterThan = 20)
    public WishlistToggleResponse toggleWishlist(String userId, WishlistItemRequest request) {
        UUID uid = UUID.fromString(userId);
        acquireUserWishlistLock(uid);
        Optional<WishlistItem> existing = wishlistRepository.findByUserIdAndProductId(uid, request.getProductId());

        boolean wishlisted;
        if (existing.isPresent()) {
            wishlistRepository.delete(existing.get());
            wishlisted = false;
        } else {
            WishlistItem item = new WishlistItem();
            item.setUserId(uid);
            item.setProductId(request.getProductId());
            item.setProductSlug(request.getProductSlug());
            item.setProductName(request.getProductName());
            item.setImageUrl(request.getImageUrl());
            item.setPrice(request.getPrice());
            item.setSalePrice(request.getSalePrice());
            item.setCategoryName(request.getCategoryName());
            item.setCreatedAt(Instant.now());
            wishlistRepository.save(item);
            wishlisted = true;
        }

        List<WishlistItemResponse> items = getWishlist(userId);
        return new WishlistToggleResponse(wishlisted, request.getProductId(), items);
    }

    @Override
    @Transactional
    public List<WishlistItemResponse> removeFromWishlist(String userId, UUID productId) {
        UUID uid = UUID.fromString(userId);
        wishlistRepository.deleteByUserIdAndProductId(uid, productId);
        return getWishlist(userId);
    }

    @Override
    @Transactional
    public List<WishlistItemResponse> clearWishlist(String userId) {
        UUID uid = UUID.fromString(userId);
        wishlistRepository.deleteByUserId(uid);
        return List.of();
    }

    private WishlistItemResponse toResponse(WishlistItem item) {
        WishlistItemResponse response = new WishlistItemResponse();
        response.setId(item.getId());
        response.setProductId(item.getProductId());
        response.setProductSlug(item.getProductSlug());
        response.setProductName(item.getProductName());
        response.setImageUrl(item.getImageUrl());
        response.setPrice(item.getPrice());
        response.setSalePrice(item.getSalePrice());
        response.setCategoryName(item.getCategoryName());
        response.setCreatedAt(item.getCreatedAt());
        return response;
    }
}
