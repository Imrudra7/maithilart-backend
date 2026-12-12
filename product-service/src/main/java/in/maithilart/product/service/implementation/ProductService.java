package in.maithilart.product.service.implementation;

import in.maithilart.common.annotation.PublishMaithilEvent;
import in.maithilart.common.concurrency.MaithilAsyncUtils;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.product.cache.ProductCacheManager;
import in.maithilart.product.client.InventoryClient;
import in.maithilart.product.client.dto.InventoryResponse;
import in.maithilart.product.dto.*;
import in.maithilart.product.entity.Product;
import in.maithilart.product.repository.ProductRepository;
import in.maithilart.product.service.IProductService;
import in.maithilart.product.service.dac.DACProductDomain;
import in.maithilart.product.util.ProductEventMetadataProvider;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;

@Service
public class ProductService implements IProductService {

	private static final int STOCK_FETCH_CHUNK_SIZE = 150;

	private final InventoryClient inventoryClient;
	private final DACProductDomain dacProductDomain;
	private final ProductEventMetadataProvider eventMetadataProvider;
	private final ProductCacheManager productCacheManager;
	private final Executor internalIoExecutor;

	public ProductService(InventoryClient inventoryClient, DACProductDomain dacProductDomain,
			ProductEventMetadataProvider eventMetadataProvider, ProductCacheManager productCacheManager) {
		this(inventoryClient, dacProductDomain, eventMetadataProvider, productCacheManager, Runnable::run);
	}

	@Autowired
	public ProductService(InventoryClient inventoryClient, DACProductDomain dacProductDomain,
			ProductEventMetadataProvider eventMetadataProvider, ProductCacheManager productCacheManager,
			@Qualifier("maithilInternalIoExecutor") Executor internalIoExecutor) {
		this.inventoryClient = inventoryClient;
		this.dacProductDomain = dacProductDomain;
		this.eventMetadataProvider = eventMetadataProvider;
		this.productCacheManager = productCacheManager;
		this.internalIoExecutor = internalIoExecutor != null ? internalIoExecutor : Runnable::run;
	}

	@PublishMaithilEvent(eventType = MaithilConstants.PRODUCT_CREATED_EVENT, entityType = MaithilConstants.ENTITY_PRODUCT, entityIdField = "id", correlationIdField = "id")
	@Override
	@Transactional
	public ProductResponse createProduct(ProductRequest request) {

		ProductResponse response = dacProductDomain.createProduct(request);
		updatedProductStockResponse(response, request);

		return response;
	}

	private void updatedProductStockResponse(ProductResponse response, ProductRequest request) {
		List<ProductVariantRequest> variantRequests = request.getVariants();
		List<ProductVariantResponse> variantResponses = response.getVariants();

		if (variantRequests == null || variantResponses == null)
			return;

		// सिन्स दोनों लिस्ट का साइज और आर्डर हमेशा सेम रहेगा
		int size = Math.min(variantRequests.size(), variantResponses.size());
		for (int i = 0; i < size; i++) {
			variantResponses.get(i).setStockQuantity(variantRequests.get(i).getStockQuantity());
		}
	}

	@Override
	public ProductResponse getProductById(UUID id) throws Exception {

		ProductResponse response = dacProductDomain.getProductById(id);

		updateRealQuantity(response);

		return response;
	}

	void updateRealQuantity(ProductResponse response) {
		if (response == null) {
			return;
		}
		populateRealQuantitiesBulk(Collections.singletonList(response));
	}

	private void populateRealQuantitiesBulk(List<ProductResponse> responses) {
		if (responses == null || responses.isEmpty()) {
			return;
		}
		List<UUID> allVariantIds = responses.stream()
				.filter(p -> p != null && p.getVariants() != null)
				.flatMap(p -> p.getVariants().stream())
				.map(ProductVariantResponse::getId)
				.filter(java.util.Objects::nonNull)
				.distinct()
				.collect(Collectors.toList());
		if (allVariantIds.isEmpty()) {
			return;
		}

		Map<UUID, Integer> stockByVariant = new HashMap<>();
		List<UUID> cacheMissIds = new ArrayList<>();
		for (UUID vid : allVariantIds) {
			Integer cached = productCacheManager.getCachedVariantStock(vid);
			if (cached != null) {
				stockByVariant.put(vid, cached);
			} else {
				cacheMissIds.add(vid);
			}
		}

		if (!cacheMissIds.isEmpty()) {
			List<InventoryResponse> stocks;
			if (cacheMissIds.size() <= STOCK_FETCH_CHUNK_SIZE) {
				stocks = inventoryClient.getBulkStocks(cacheMissIds).getData();
			} else {
				List<List<UUID>> chunks = new ArrayList<>();
				for (int i = 0; i < cacheMissIds.size(); i += STOCK_FETCH_CHUNK_SIZE) {
					chunks.add(cacheMissIds.subList(i, Math.min(cacheMissIds.size(), i + STOCK_FETCH_CHUNK_SIZE)));
				}
				List<MaithilAsyncUtils.TaskOutcome<List<UUID>, List<InventoryResponse>>> outcomes =
						MaithilAsyncUtils.fanOutCollect(
								chunks,
								chunk -> inventoryClient.getBulkStocks(chunk).getData(),
								internalIoExecutor,
								6000L);
				stocks = new ArrayList<>();
				for (var outcome : outcomes) {
					if (outcome.isSuccess() && outcome.result() != null) {
						stocks.addAll(outcome.result());
					}
				}
			}
			if (stocks != null) {
				for (InventoryResponse stock : stocks) {
					if (stock != null && stock.getVariantId() != null) {
						Integer avail = stock.getAvailableQuantity() != null ? stock.getAvailableQuantity() : 0;
						stockByVariant.put(stock.getVariantId(), avail);
						productCacheManager.putVariantStock(stock.getVariantId(), avail);
					}
				}
			}
		}

		if (stockByVariant.isEmpty()) {
			return;
		}
		for (ProductResponse response : responses) {
			if (response != null && response.getVariants() != null) {
				for (ProductVariantResponse variant : response.getVariants()) {
					Integer avail = stockByVariant.get(variant.getId());
					if (avail != null) {
						variant.setStockQuantity(avail);
					}
				}
			}
		}
	}

	private void updatedProductStockResponse(ProductResponse response, List<InventoryResponse> stocks) {

		// List<ProductVariantRequest> variantRequest = request.getVariants();
		List<ProductVariantResponse> variantResponse = response.getVariants();
		for (int i = 0; i < variantResponse.size(); i++) {
			UUID resID = variantResponse.get(i).getId();
			for (int j = 0; j < stocks.size(); j++) {
				UUID reqID = stocks.get(j).getVariantId();
				Integer stock = stocks.get(j).getAvailableQuantity();
				if (null != resID && null != reqID && reqID.equals(resID)) {
					variantResponse.get(i).setStockQuantity(stock);
					break;
				}
			}
		}
	}

	@Override
	public ProductResponse getActiveProductById(UUID id) {
		// Hum 'findByIdAndActive' use karenge taaki Inactive products Public ko na
		// dikhein
		// (Note: Agar Admin portal ke liye API hai, to alag method banega findById)

		ProductResponse response = dacProductDomain.getActiveProductById(id);

		updateRealQuantity(response);
		return response;
	}

	// --- Private Helper Mapper ---
	private ProductResponse mapToResponse(Product product) {
		ProductResponse response = new ProductResponse();
		response.setId(product.getId());
		response.setName(product.getName());
		response.setSlug(product.getSlug());
		response.setDescription(product.getDescription());
		response.setCategoryId(product.getCategoryId());
		response.setMerchantId(product.getMerchantId());
		response.setType(product.getType());
		response.setAttributes(product.getAttributes());
		response.setImageUrl(product.getImageUrl());
		List<String> urls = product.getImageUrls();
		if (urls != null && !urls.isEmpty()) {
			response.setImageUrls(urls);
		} else if (product.getImageUrl() != null && !product.getImageUrl().isBlank()) {
			response.setImageUrls(List.of(product.getImageUrl()));
		} else {
			response.setImageUrls(List.of());
		}
		response.setActive(product.isActive());
		response.setCreatedAt(product.getCreatedAt());

		if (product.getVariants() != null) {
			List<ProductVariantResponse> variantResponses = product.getVariants().stream().map(v -> {
				ProductVariantResponse vr = new ProductVariantResponse();
				vr.setId(v.getId());
				vr.setSkuCode(v.getSkuCode());
				vr.setPrice(v.getPrice());
				vr.setSalePrice(v.getSalePrice());
				// vr.setStockQuantity(v.getStockQuantity());
				vr.setVariantAttributes(v.getVariantAttributes());
				vr.setActive(v.isActive());
				return vr;
			}).collect(Collectors.toList());
			response.setVariants(variantResponses);
		}
		return response;
	}

	@Override
	public ProductResponse getProductBySlug(String slug) {
		ProductResponse response = dacProductDomain.getProductBySlug(slug);

		updateRealQuantity(response);

		return response;
	}

	@Override
	public List<ProductResponse> getAllActiveProducts() {
		return productCacheManager.getAllActive(() -> {
			List<ProductResponse> responses = dacProductDomain.getAllActiveProducts();
			populateRealQuantitiesBulk(responses);
			return responses;
		});
	}

	@Override
	public Map<String, Object> getActiveProductsPage(int page, int size) {
		int safePage = Math.max(page, 0);
		int safeSize = Math.min(Math.max(size, 1), 100);
		List<ProductResponse> all = getAllActiveProducts();
		int total = all != null ? all.size() : 0;
		int fromIndex = Math.min(safePage * safeSize, total);
		int toIndex = Math.min(fromIndex + safeSize, total);
		List<ProductResponse> content = total == 0 ? Collections.emptyList() : all.subList(fromIndex, toIndex);

		Map<String, Object> result = new HashMap<>();
		result.put("content", content);
		result.put("page", safePage);
		result.put("size", safeSize);
		result.put("totalElements", total);
		result.put("totalPages", safeSize > 0 ? (int) Math.ceil((double) total / safeSize) : 0);
		return result;
	}

	@PublishMaithilEvent(eventType = MaithilConstants.PRODUCT_DELETED, entityType = MaithilConstants.ENTITY_PRODUCT, entityIdField = "id", correlationIdField = "id")
	@Override
	@Transactional
	public ProductResponse deleteProduct(UUID id) {
		ProductResponse response = dacProductDomain.deleteProduct(id);
		addProductUpdateEventMetadata(response);
		return response;
	}

	@PublishMaithilEvent(eventType = MaithilConstants.PRODUCT_UPDATED, entityType = MaithilConstants.ENTITY_PRODUCT, entityIdField = "id", correlationIdField = "id")
	@Override
	@Transactional
	public ProductResponse toggleProductStatus(UUID id) {

		ProductResponse response = dacProductDomain.toggleProductStatus(id);
		updateRealQuantity(response);
		addProductUpdateEventMetadata(response);
		return response;
	}

	@PublishMaithilEvent(eventType = MaithilConstants.PRODUCT_UPDATED, entityType = MaithilConstants.ENTITY_PRODUCT, entityIdField = "id", correlationIdField = "id")
	@Override
	@Transactional
	public ProductResponse updateProduct(UUID id, ProductRequest request) {

		ProductResponse response = dacProductDomain.updateProduct(id, request);

		updatedProductStockResponse(response, request);
		addProductUpdateEventMetadata(response);

		return response;
	}

	private void addProductUpdateEventMetadata(ProductResponse response) {
		if (response == null || response.getId() == null) {
			return;
		}

		Instant updateInstant = response.getUpdatedAt() != null ? response.getUpdatedAt() : Instant.now();
		eventMetadataProvider.getEventMetadata().put("IDEMPOTENCY-VALUE", updateInstant.toString());
	}

	@Override
	public List<ProductResponse> getAllProducts() {

		List<ProductResponse> responses = dacProductDomain.getAllProducts();
		populateRealQuantitiesBulk(responses);
		return responses;
	}

	@Override
	public List<ProductResponse> getProductsByIds(List<UUID> productIds) {
		if (productIds == null || productIds.isEmpty()) {
			return Collections.emptyList();
		}
		List<UUID> distinctIds = productIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
		if (distinctIds.isEmpty()) {
			return Collections.emptyList();
		}
		List<ProductResponse> responses = new ArrayList<>(distinctIds.size());
		if (distinctIds.size() == 1) {
			try {
				ProductResponse prod = dacProductDomain.getActiveProductById(distinctIds.get(0));
				if (prod != null) {
					responses.add(prod);
				}
			} catch (Exception ex) {
				// Skip missing/inactive product cleanly when enriching bulk requests (e.g., Cart)
			}
		} else {
			List<MaithilAsyncUtils.TaskOutcome<UUID, ProductResponse>> outcomes = MaithilAsyncUtils.fanOutCollect(
					distinctIds,
					id -> {
						try {
							return dacProductDomain.getActiveProductById(id);
						} catch (Exception ex) {
							return null;
						}
					},
					internalIoExecutor,
					5000L);
			for (var outcome : outcomes) {
				if (outcome.isSuccess() && outcome.result() != null) {
					responses.add(outcome.result());
				}
			}
		}
		populateRealQuantitiesBulk(responses);
		return responses;
	}
}
