package in.maithilart.product.service.dac;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.cache.annotation.CacheEvict;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.constants.MaithilConstants.CacheConstants;
import in.maithilart.common.exception.MaithilException;
import in.maithilart.product.cache.ProductCacheManager;
import in.maithilart.product.dto.ProductRequest;
import in.maithilart.product.dto.ProductResponse;
import in.maithilart.product.dto.ProductVariantRequest;
import in.maithilart.product.dto.ProductVariantResponse;
import in.maithilart.product.entity.Product;
import in.maithilart.product.entity.ProductVariant;
import in.maithilart.product.repository.ProductRepository;
import in.maithilart.product.util.SkuUtil;

@Service
public class DACProductDomain {

	private final ProductRepository productRepository;
	private final ProductCacheManager productCacheManager;

	public DACProductDomain(ProductRepository productRepository, ProductCacheManager productCacheManager) {
		this.productRepository = productRepository;
		this.productCacheManager = productCacheManager;
	}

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
		response.setUpdatedAt(product.getUpdatedAt());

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

	public ProductResponse getProductById(UUID id) {

		return productRepository.findById(id).map(this::mapToResponse).orElseThrow(
				() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND, "Product not found with ID: " + id));
	}

	public ProductResponse getActiveProductById(UUID id) {

		return productCacheManager.getOrLoad(id,
				() -> productRepository.findByIdAndActive(id).map(this::mapToResponse)
						.orElseThrow(() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND,
								"Product not found with ID: " + id)));
	}

	public ProductResponse getProductBySlug(String slug) {

		return productCacheManager.getOrLoad(slug,
				() -> productRepository.findBySlugAndIsActiveTrue(slug).map(this::mapToResponse)
						.orElseThrow(() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND,
								"Product not found or is inactive")));
	}

	public List<ProductResponse> getAllActiveProducts() {
		List<ProductResponse> response = productRepository.findAllByIsActiveTrue().stream().map(this::mapToResponse)
				.collect(Collectors.toList());
		return response;
	}

	public ProductResponse toggleProductStatus(UUID id) {

		Product product = productRepository.findById(id)
				.orElseThrow(() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND,
						"Product nahi mila status badalne ke liye!"));

		product.setActive(!product.isActive());

		Product updatedProduct = productRepository.save(product);

		ProductResponse response = mapToResponse(updatedProduct);

		if (response.isActive()) {

			productCacheManager.put(response);

		} else {

			productCacheManager.evict(response);
		}

		return response;
	}

	public ProductResponse updateProduct(UUID id, ProductRequest request) {

		Product product = productRepository.findById(id).orElseThrow(
				() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND, "Product nahi mila update karne ke liye!"));

		if (request.getName() != null && !request.getName().isBlank()) {
			product.setName(request.getName());
		}
		if (request.getDescription() != null) {
			product.setDescription(request.getDescription());
		}
		if (request.getCategoryId() != null) {
			product.setCategoryId(request.getCategoryId());
		}
		if (request.getMerchantId() != null) {
			product.setMerchantId(request.getMerchantId());
		}
		if (request.getAttributes() != null) {
			product.setAttributes(request.getAttributes());
		}
		if (request.getImageUrls() != null && !request.getImageUrls().isEmpty()) {
			product.setImageUrls(new ArrayList<>(request.getImageUrls()));
			product.setImageUrl(request.getImageUrls().get(0));
		} else if (request.getImageUrl() != null && !request.getImageUrl().isBlank()) {
			product.setImageUrl(request.getImageUrl());
			product.setImageUrls(new ArrayList<>(List.of(request.getImageUrl())));
		}

		if (product.getVariants() == null) {
			product.setVariants(new ArrayList<>());
		}

		Map<UUID, ProductVariant> existingVariants = product.getVariants().stream()
				.filter(variant -> variant.getId() != null)
				.collect(Collectors.toMap(ProductVariant::getId, Function.identity()));

		Set<UUID> requestedExistingVariantIds = new HashSet<>();
		List<ProductVariant> variantsToAdd = new ArrayList<>();

		if (request.getVariants() != null) {
			for (ProductVariantRequest vReq : request.getVariants()) {
				ProductVariant variant = null;

				if (vReq.getId() != null) {
					variant = existingVariants.get(vReq.getId());
					if (variant == null) {
						throw new MaithilException(MaithilConstants.FAILED_STATUS,
								"Variant does not belong to this product: " + vReq.getId());
					}
					requestedExistingVariantIds.add(vReq.getId());
				}

				if (variant == null) {
					variant = new ProductVariant();
					variantsToAdd.add(variant);
				}

				if (vReq.getSkuCode() == null || vReq.getSkuCode().trim().isEmpty()) {
					if (variant.getSkuCode() == null || variant.getSkuCode().trim().isEmpty()) {
						variant.setSkuCode(SkuUtil.generateSku(product, variant, "PAINTING"));
					}
				} else {
					variant.setSkuCode(vReq.getSkuCode().toUpperCase().trim());
				}
				variant.setPrice(vReq.getPrice());
				variant.setSalePrice(vReq.getSalePrice());

				variant.setVariantAttributes(vReq.getVariantAttributes());
				variant.setActive(true);
				variant.setProduct(product);
			}
		}

		product.getVariants().removeIf(
				variant -> variant.getId() != null && !requestedExistingVariantIds.contains(variant.getId()));
		product.getVariants().addAll(variantsToAdd);

		Product updatedProduct = productRepository.save(product);
		ProductResponse response = mapToResponse(updatedProduct);

		productCacheManager.put(response);

		return response;
	}

	public List<ProductResponse> getAllProducts() {
		List<ProductResponse> responses = productRepository.findAll().stream().map(this::mapToResponse)
				.collect(Collectors.toList());
		return responses;
	}

	public ProductResponse createProduct(ProductRequest request) {

		Product product = new Product();
		product.setName(request.getName());
		product.setDescription(request.getDescription());
		product.setCategoryId(request.getCategoryId());
		product.setMerchantId(request.getMerchantId());
		product.setType(request.getType());
		product.setAttributes(request.getAttributes());
		if (request.getImageUrls() != null && !request.getImageUrls().isEmpty()) {
			product.setImageUrls(new ArrayList<>(request.getImageUrls()));
			product.setImageUrl(request.getImageUrls().get(0));
		} else if (request.getImageUrl() != null && !request.getImageUrl().isBlank()) {
			product.setImageUrl(request.getImageUrl());
			product.setImageUrls(new ArrayList<>(List.of(request.getImageUrl())));
		}
		product.setImageUrl(request.getImageUrl());
		if (request.getImageUrls() != null && !request.getImageUrls().isEmpty()) {
			product.setImageUrls(new ArrayList<>(request.getImageUrls()));
			if (product.getImageUrl() == null || product.getImageUrl().isBlank()) {
				product.setImageUrl(request.getImageUrls().get(0));
			}
		} else if (request.getImageUrl() != null && !request.getImageUrl().isBlank()) {
			product.setImageUrls(new ArrayList<>(List.of(request.getImageUrl())));
		}
		product.setActive(true);

		if (request.getVariants() != null) {
			List<ProductVariant> variantEntities = new ArrayList<>();

			for (ProductVariantRequest varReq : request.getVariants()) {
				ProductVariant variant = new ProductVariant();
				if (varReq.getSkuCode() == null || varReq.getSkuCode().trim().isEmpty()) {

					String sku = SkuUtil.generateSku(product, variant, "PAINTING");
					variant.setSkuCode(sku);
				} else {
					variant.setSkuCode(varReq.getSkuCode().toUpperCase().trim());
				}
				variant.setPrice(varReq.getPrice());
				variant.setSalePrice(varReq.getSalePrice());

				variant.setVariantAttributes(varReq.getVariantAttributes());
				variant.setActive(true);

				variant.setProduct(product);

				variantEntities.add(variant);
			}
			product.setVariants(variantEntities);
		}

		Product savedProduct = productRepository.save(product);

		ProductResponse response = mapToResponse(savedProduct);
		productCacheManager.put(response);
		return response;
	}

	public ProductResponse deleteProduct(UUID id) {

		Product product = productRepository.findById(id)
				.orElseThrow(() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND,
						"Bhai, ye product mil hi nahi raha delete karne ke liye!"));

		productRepository.delete(product);
		ProductResponse response = mapToResponse(product);
		productCacheManager.evict(response);
		return response;

	}

}
