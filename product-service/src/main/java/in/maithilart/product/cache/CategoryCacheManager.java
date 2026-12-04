package in.maithilart.product.cache;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.type.TypeReference;

import in.maithilart.common.cache.MaithilCacheManager;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.product.dto.CategoryResponse;

@Service
public class CategoryCacheManager {

	private static final Duration CATEGORY_CACHE_TTL = Duration.ofMinutes(MaithilConstants.CacheConstants.TTL_MINUTES);

	private final MaithilCacheManager cacheManager;

	@Autowired(required = false)
	private RedisTemplate<String, Object> redisTemplate;

	public CategoryCacheManager(MaithilCacheManager cacheManager) {
		this.cacheManager = cacheManager;
	}

	public List<CategoryResponse> getOrLoadFlat(UUID merchantId, Supplier<List<CategoryResponse>> loader) {

		String key = getFlatKey(merchantId);

		List<CategoryResponse> cached = cacheManager.get(key,  new TypeReference<List<CategoryResponse>>() {});

		if (cached != null) {
			return cached;
		}

		List<CategoryResponse> response = loader.get();

		cacheManager.put(key, response, CATEGORY_CACHE_TTL);

		return response;
	}

	public List<CategoryResponse> getOrLoadTree(UUID merchantId, Supplier<List<CategoryResponse>> loader) {

		String key = getTreeKey(merchantId);

		List<CategoryResponse> cached = cacheManager.get(key,  new TypeReference<List<CategoryResponse>>() {});

		if (cached != null) {
			return cached;
		}

		List<CategoryResponse> response = loader.get();

		cacheManager.put(key, response, CATEGORY_CACHE_TTL);

		return response;
	}

	public void put(CategoryResponse response) {

		if (response == null || response.getId() == null) {
			return;
		}

		cacheManager.put(getCategoryIdKey(response.getId()), response, CATEGORY_CACHE_TTL);
	}

	public CategoryResponse get(UUID categoryId) {

		if (categoryId == null) {
			return null;
		}

		return cacheManager.get(getCategoryIdKey(categoryId), CategoryResponse.class);
	}

	public void evict(UUID merchantId) {

		cacheManager.delete(getFlatKey(merchantId));
		cacheManager.delete(getTreeKey(merchantId));
	}

	public void evict(CategoryResponse response) {

		if (response == null) {
			return;
		}

		cacheManager.delete(getCategoryIdKey(response.getId()));
	}

	public void evictAll(UUID merchantId) {

		evict(merchantId);

		cacheManager.delete(getCategoryIdKey(null));
	}

	/**
	 * Invalidates cached flat/tree category lists affected by a category change.
	 */
	public void evictAllLists(UUID merchantId) {
		evict((UUID) null);
		if (merchantId != null) {
			evict(merchantId);
			return;
		}
		if (redisTemplate != null) {
			try {
				Set<String> keys = redisTemplate.keys(MaithilConstants.CacheConstants.CATEGORY + "*");
				if (keys != null && !keys.isEmpty()) {
					redisTemplate.delete(keys);
				}
			} catch (Exception ignored) {
				// Fallback to global eviction already done above
			}
		}
	}

	private String getCategoryIdKey(UUID id) {

		return MaithilConstants.CacheConstants.CATEGORY_ID + id;
	}

	private String getFlatKey(UUID merchantId) {

		if (merchantId == null) {
			return MaithilConstants.CacheConstants.CATEGORY + "global:flat";
		}

		return MaithilConstants.CacheConstants.CATEGORY + "merchant:" + merchantId + ":flat";
	}

	private String getTreeKey(UUID merchantId) {

		if (merchantId == null) {
			return MaithilConstants.CacheConstants.CATEGORY + "global:tree";
		}

		return MaithilConstants.CacheConstants.CATEGORY + "merchant:" + merchantId + ":tree";
	}
}