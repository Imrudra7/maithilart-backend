package in.maithilart.user.service.implementation;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.core.type.TypeReference;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import in.maithilart.common.annotation.TrackExecutionTime;
import in.maithilart.common.cache.MaithilCacheManager;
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
    private static final Duration WISHLIST_CACHE_TTL = Duration.ofSeconds(20);
    private static final String WISHLIST_KEY_PREFIX = "user:wishlist:";

    private final WishlistRepository wishlistRepository;
    private final MaithilCacheManager cacheManager;

    @PersistenceContext
    private EntityManager entityManager;

    public WishlistService(WishlistRepository wishlistRepository, MaithilCacheManager cacheManager) {
        this.wishlistRepository = wishlistRepository;
        this.cacheManager = cacheManager;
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
        String key = WISHLIST_KEY_PREFIX + userId;
        List<WishlistItemResponse> cached = cacheManager.get(key, new TypeReference<List<WishlistItemResponse>>() {});
        if (cached != null) {
            return cached;
        }
        List<WishlistItemResponse> fresh = loadWishlistFresh(userId);
        cacheManager.put(key, fresh, WISHLIST_CACHE_TTL);
        return fresh;
    }

    private List<WishlistItemResponse> loadWishlistFresh(String userId) {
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

        List<WishlistItemResponse> items = loadWishlistFresh(userId);
        cacheManager.put(WISHLIST_KEY_PREFIX + userId, items, WISHLIST_CACHE_TTL);
        return new WishlistToggleResponse(wishlisted, request.getProductId(), items);
    }

    @Override
    @Transactional
    public List<WishlistItemResponse> removeFromWishlist(String userId, UUID productId) {
        UUID uid = UUID.fromString(userId);
        wishlistRepository.deleteByUserIdAndProductId(uid, productId);
        List<WishlistItemResponse> items = loadWishlistFresh(userId);
        cacheManager.put(WISHLIST_KEY_PREFIX + userId, items, WISHLIST_CACHE_TTL);
        return items;
    }

    @Override
    @Transactional
    public List<WishlistItemResponse> clearWishlist(String userId) {
        UUID uid = UUID.fromString(userId);
        wishlistRepository.deleteByUserId(uid);
        cacheManager.delete(WISHLIST_KEY_PREFIX + userId);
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
