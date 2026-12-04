package in.maithilart.product.cache;

import java.time.Duration;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.stereotype.Service;

import in.maithilart.common.cache.MaithilCacheManager;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.product.dto.MerchantResponse;

@Service
public class MerchantCacheManager {

	private static final Duration MERCHANT_CACHE_TTL = Duration.ofMinutes(MaithilConstants.CacheConstants.TTL_MINUTES);

	private final MaithilCacheManager cacheManager;

	public MerchantCacheManager(MaithilCacheManager cacheManager) {
		this.cacheManager = cacheManager;
	}

	public MerchantResponse getOrLoad(UUID merchantId, Supplier<MerchantResponse> loader) {

		MerchantResponse cached = get(merchantId);

		if (cached != null) {
			return cached;
		}

		MerchantResponse response = loader.get();

		put(response);

		return response;
	}

	public void put(MerchantResponse merchant) {

		if (merchant == null || merchant.getId() == null) {
			return;
		}

		cacheManager.put(getIdKey(merchant.getId()), merchant, MERCHANT_CACHE_TTL);
	}

	public MerchantResponse get(UUID merchantId) {

		if (merchantId == null) {
			return null;
		}

		return cacheManager.get(getIdKey(merchantId), MerchantResponse.class);
	}

	public MerchantResponse getById(UUID merchantId) {
		return get(merchantId);
	}

	public void evict(UUID merchantId) {

		if (merchantId == null) {
			return;
		}

		cacheManager.delete(getIdKey(merchantId));
	}

	public void evict(MerchantResponse merchant) {

		if (merchant == null) {
			return;
		}

		evict(merchant.getId());
	}

	public boolean exists(UUID merchantId) {

		if (merchantId == null) {
			return false;
		}

		return cacheManager.exists(getIdKey(merchantId));
	}

	public void refreshExpiry(UUID merchantId) {

		if (merchantId == null) {
			return;
		}

		cacheManager.expire(getIdKey(merchantId), MERCHANT_CACHE_TTL);
	}

	private String getIdKey(UUID merchantId) {

		return MaithilConstants.CacheConstants.MERCHANT_ID + merchantId;
	}

}