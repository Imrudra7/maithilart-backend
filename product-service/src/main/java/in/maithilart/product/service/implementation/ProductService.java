package in.maithilart.product.service.implementation;

import in.maithilart.common.annotation.PublishMaithilEvent;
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

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ProductService implements IProductService {

	private final InventoryClient inventoryClient;
	private final DACProductDomain dacProductDomain;
	private final ProductEventMetadataProvider eventMetadataProvider;

	// Constructor Injection
	public ProductService(InventoryClient inventoryClient, DACProductDomain dacProductDomain,
			ProductEventMetadataProvider eventMetadataProvider) {
		this.inventoryClient = inventoryClient;
		this.dacProductDomain = dacProductDomain;
		this.eventMetadataProvider = eventMetadataProvider;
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
		List<UUID> variantIds = new ArrayList<>();

		response.getVariants().forEach(var -> {
			variantIds.add(var.getId());
		});

		List<InventoryResponse> stocks = inventoryClient.getBulkStocks(variantIds).getData();

		updatedProductStockResponse(response, stocks);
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

		List<ProductResponse> responses = dacProductDomain.getAllActiveProducts();
		for (ProductResponse response : responses)
			updateRealQuantity(response);
		return responses;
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
		for (ProductResponse response : responses)
			updateRealQuantity(response);
		return responses;
	}

	@Override
	public List<ProductResponse> getProductsByIds(List<UUID> productIds) {
		List<ProductResponse> response = new ArrayList<>();
		for (UUID u : productIds) {
			response.add(getActiveProductById(u));
		}
		return response;
	}
}
