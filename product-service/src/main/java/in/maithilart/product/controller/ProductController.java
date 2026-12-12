package in.maithilart.product.controller;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.product.dto.ProductRequest;
import in.maithilart.product.dto.ProductResponse;
import in.maithilart.product.service.IProductService;
import in.maithilart.product.service.implementation.ImageService;
import jakarta.validation.Valid;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/product/api")
public class ProductController {
	private static final Logger log = LoggerFactory.getLogger(ProductController.class);

	private final IProductService productService;
	private final ImageService imageService;

	public ProductController(IProductService productService, ImageService imageService) {
		this.productService = productService;
		this.imageService = imageService;
	}

	@PreAuthorize("hasRole('ADMIN')")
	@PostMapping(value = "/admin/create", consumes = { MediaType.MULTIPART_FORM_DATA_VALUE })
	public ResponseEntity<MaithilResponse<ProductResponse>> createProduct(
			@RequestPart("product") @Valid ProductRequest productRequest,
			@RequestPart(value = "image", required = false) MultipartFile imageFile,
			@RequestPart(value = "images", required = false) List<MultipartFile> imageFiles
	) throws IOException {
		log.info("Creating Product: " + productRequest.getName());
		List<String> allUrls = new ArrayList<>();
		if (productRequest.getImageUrls() != null) {
			for (String url : productRequest.getImageUrls()) {
				if (url != null && !url.isBlank() && !allUrls.contains(url)) {
					allUrls.add(url);
				}
			}
		}
		if (imageFile != null && !imageFile.isEmpty()) {
			allUrls.add(imageService.uploadImage(imageFile, "products"));
		}
		if (imageFiles != null) {
			for (MultipartFile file : imageFiles) {
				if (file != null && !file.isEmpty()) {
					allUrls.add(imageService.uploadImage(file, "products"));
				}
			}
		}
		if (!allUrls.isEmpty()) {
			productRequest.setImageUrls(allUrls);
			productRequest.setImageUrl(allUrls.get(0));
		}

		ProductResponse response = productService.createProduct(productRequest);

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.PRODUCT_CREATED_EVENT,
				MaithilConstants.PRODUCT_CREATED_MESSAGE, response));
	}

	@GetMapping("/public/{id}")
	public ResponseEntity<MaithilResponse<ProductResponse>> getProduct(@PathVariable UUID id) throws Exception{

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.PRODUCT_FETCHED,
				MaithilConstants.PRODUCT_FETCHED_MESSAGE, productService.getActiveProductById(id)));
	}

	@GetMapping("/admin/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<MaithilResponse<ProductResponse>> getProductAdmin(@PathVariable UUID id) throws Exception{

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.PRODUCT_FETCHED,
				MaithilConstants.PRODUCT_FETCHED_MESSAGE, productService.getProductById(id)));
	}

	@GetMapping("/public/slug/{slug}")
	public ResponseEntity<MaithilResponse<ProductResponse>> getProductBySlug(@PathVariable String slug)throws Exception {
		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.PRODUCT_FETCHED,
				MaithilConstants.PRODUCT_FETCHED_MESSAGE, productService.getProductBySlug(slug)));

	}

	@GetMapping("/public/all")
	public ResponseEntity<MaithilResponse<List<ProductResponse>>> getAllActiveProducts() throws Exception{

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.PRODUCTS_FETCHED,
				MaithilConstants.PRODUCTS_FETCHED_MESSAGE, productService.getAllActiveProducts()));
	}

	@GetMapping("/public/page")
	public ResponseEntity<MaithilResponse<Map<String, Object>>> getActiveProductsPage(
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) throws Exception {

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.PRODUCTS_FETCHED,
				MaithilConstants.PRODUCTS_FETCHED_MESSAGE, productService.getActiveProductsPage(page, size)));
	}

	@GetMapping("/admin/all")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<MaithilResponse<List<ProductResponse>>> getAllProducts() throws Exception{

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.PRODUCTS_FETCHED,
				MaithilConstants.PRODUCTS_FETCHED_MESSAGE, productService.getAllProducts()));
	}

	@DeleteMapping("/admin/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<MaithilResponse<ProductResponse>> deleteProduct(@PathVariable UUID id) throws Exception{

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.PRODUCT_DELETED,
				MaithilConstants.PRODUCT_DELETED_MESSAGE, productService.deleteProduct(id)));
	}

	@PatchMapping("/admin/{id}/toggle-status")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<MaithilResponse<ProductResponse>> toggleStatus(@PathVariable UUID id) throws Exception{

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.PRODUCT_FETCHED,
				MaithilConstants.PRODUCT_FETCHED_MESSAGE, productService.toggleProductStatus(id)));
	}

	@PreAuthorize("hasRole('ADMIN')")
	@PutMapping(value = "/admin/{id}", consumes = { MediaType.MULTIPART_FORM_DATA_VALUE })
	public ResponseEntity<MaithilResponse<ProductResponse>> updateProduct(@PathVariable UUID id,
			@RequestPart("product") @Valid ProductRequest productRequest,
			@RequestPart(value = "image", required = false) MultipartFile imageFile,
			@RequestPart(value = "images", required = false) List<MultipartFile> imageFiles
	) throws Exception {

		List<String> allUrls = new ArrayList<>();
		if (productRequest.getImageUrls() != null) {
			for (String url : productRequest.getImageUrls()) {
				if (url != null && !url.isBlank() && !allUrls.contains(url)) {
					allUrls.add(url);
				}
			}
		}
		if (imageFile != null && !imageFile.isEmpty()) {
			allUrls.add(imageService.uploadImage(imageFile, "products"));
		}
		if (imageFiles != null) {
			for (MultipartFile file : imageFiles) {
				if (file != null && !file.isEmpty()) {
					allUrls.add(imageService.uploadImage(file, "products"));
				}
			}
		}
		if (!allUrls.isEmpty()) {
			productRequest.setImageUrls(allUrls);
			productRequest.setImageUrl(allUrls.get(0));
		}

		ProductResponse response = productService.updateProduct(id, productRequest);

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.PRODUCT_UPDATED,
				MaithilConstants.PRODUCT_UPDATED_MESSAGE, response));
	}

	@GetMapping("/internal/{id}")
	public ResponseEntity<MaithilResponse<ProductResponse>> getProductInternal(@PathVariable UUID id)throws Exception {

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.PRODUCT_FETCHED,
				MaithilConstants.PRODUCT_FETCHED_MESSAGE, productService.getActiveProductById(id)));
	}

	@PostMapping("/internal/bulk")
	public ResponseEntity<List<ProductResponse>> getProductsBulk(@RequestBody List<UUID> productIds) throws Exception{

		return ResponseEntity.ok(productService.getProductsByIds(productIds));
	}
}