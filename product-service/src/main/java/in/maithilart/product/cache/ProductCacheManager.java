package in.maithilart.product.cache;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.type.TypeReference;

import in.maithilart.common.cache.MaithilCacheManager;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.product.dto.CategoryResponse;
import in.maithilart.product.dto.ProductResponse;

@Service
public class ProductCacheManager {

	private static final Logger log = LoggerFactory.getLogger(ProductCacheManager.class);
	private static final Duration PRODUCT_CACHE_TTL = Duration.ofMinutes(MaithilConstants.CacheConstants.TTL_MINUTES);
	private static final Duration CATALOG_LIST_CACHE_TTL = Duration.ofSeconds(30);
	private static final Duration STOCK_CACHE_TTL = Duration.ofSeconds(10);
	private static final String ACTIVE_PRODUCTS_LIST_KEY = "product:active:all";
	private static final String VARIANT_STOCK_KEY_PREFIX = "product:variant-stock:";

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

		evictAllActive();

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
	    evictAllActive();
	}

	public void evictAllActive() {
		cacheManager.delete(ACTIVE_PRODUCTS_LIST_KEY);
	}

	public List<ProductResponse> getAllActive(Supplier<List<ProductResponse>> loader) {
		List<ProductResponse> cached = cacheManager.get(ACTIVE_PRODUCTS_LIST_KEY,
				new TypeReference<List<ProductResponse>>() {
				});
		if (cached != null) {
			return cached;
		}
		List<ProductResponse> loaded = loader.get();
		if (loaded != null) {
			cacheManager.put(ACTIVE_PRODUCTS_LIST_KEY, loaded, CATALOG_LIST_CACHE_TTL);
		}
		return loaded;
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

	public Integer getCachedVariantStock(UUID variantId) {
		if (variantId == null) {
			return null;
		}
		return cacheManager.get(VARIANT_STOCK_KEY_PREFIX + variantId, Integer.class);
	}

	public void putVariantStock(UUID variantId, Integer availableQuantity) {
		if (variantId == null || availableQuantity == null) {
			return;
		}
		cacheManager.put(VARIANT_STOCK_KEY_PREFIX + variantId, availableQuantity, STOCK_CACHE_TTL);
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