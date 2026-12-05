package in.maithilart.product.service;

import in.maithilart.product.dto.ProductRequest;
import in.maithilart.product.dto.ProductResponse;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface IProductService {
    
    // Admin: Product create karna
    ProductResponse createProduct(ProductRequest request);

    // Public: Product fetch karna
    ProductResponse getProductById(UUID id) throws Exception;

	ProductResponse getActiveProductById(UUID id)  throws Exception;

	ProductResponse getProductBySlug(String slug) throws Exception;

	List<ProductResponse> getAllActiveProducts() throws Exception;

	Map<String, Object> getActiveProductsPage(int page, int size) throws Exception;

	ProductResponse deleteProduct(UUID id) throws Exception;

	ProductResponse toggleProductStatus(UUID id) throws Exception;

	ProductResponse updateProduct(UUID id, ProductRequest request) throws Exception;

	List<ProductResponse>  getAllProducts() throws Exception;

	List<ProductResponse> getProductsByIds(List<UUID> productIds) throws Exception;
}