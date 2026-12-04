package in.maithilart.product.cache;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;


import in.maithilart.common.cache.MaithilCacheManager;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.product.dto.CategoryResponse;
import in.maithilart.product.dto.ProductResponse;

@Service
public class ProductCacheManager {

	private static final Logger log = LoggerFactory.getLogger(ProductCacheManager.class);
	private static final Duration PRODUCT_CACHE_TTL = Duration.ofMinutes(MaithilConstants.CacheConstants.TTL_MINUTES);

	private final MaithilCacheManager cacheManager;

	public ProductCacheManager(MaithilCacheManager cacheManager) {
		this.cacheManager = cacheManager;
	}

	public void put(ProductResponse product) {

		if (product == null || product.getId() == null) {
			
			return;
		}

		cacheManager.put(getIdKey(product.getId()), product, PRODUCT_CACHE_TTL);

		cacheManager.put(getSlugKey(product.getSlug()), product, PRODUCT_CACHE_TTL);

	}

	public ProductResponse get(UUID productId) {

		if (productId == null) {
			return null;
		}

		return cacheManager.get(getIdKey(productId), ProductResponse.class);
	}

	public ProductResponse get(String producSlug) {

		if (producSlug == null) {
			return null;
		}

		return cacheManager.get(getSlugKey(producSlug), ProductResponse.class);
	}

	public ProductResponse getBySlug(String slug) {

		return cacheManager.get(getSlugKey(slug), ProductResponse.class);
	}

	public ProductResponse getById(UUID id) {

		return cacheManager.get(getIdKey(id), ProductResponse.class);
	}

	public void evict(ProductResponse product) {

	    if (product == null) {
	        return;
	    }

	    cacheManager.delete(getIdKey(product.getId()));
	    cacheManager.delete(getSlugKey(product.getSlug()));
	}

	public boolean exists(UUID productId) {

		if (productId == null) {
			return false;
		}

		return cacheManager.exists(getIdKey(productId));
	}

	public void refreshExpiry(UUID productId) {

		if (productId == null) {
			return;
		}

		cacheManager.expire(getIdKey(productId), PRODUCT_CACHE_TTL);
	}

	private String getIdKey(UUID productId) {

		return MaithilConstants.CacheConstants.PRODUCT_ID + productId;
	}

	private String getSlugKey(String slug) {
		return MaithilConstants.CacheConstants.PRODUCT_SLUG + slug;
	}

	public ProductResponse getOrLoad(UUID id, Supplier<ProductResponse> loader) {

		ProductResponse cached = get(id);

		if (cached != null) {
			return cached;
		}

		ProductResponse response = loader.get();

		put(response);

		return response;
	}

	public ProductResponse getOrLoad(String slug, Supplier<ProductResponse> loader) {

		ProductResponse cached = get(slug);

		if (cached != null) {
			return cached;
		}

		ProductResponse response = loader.get();

		put(response);

		return response;
	}
	
	
}