package in.maithilart.product.service;

import in.maithilart.product.dto.CategoryRequest;
import in.maithilart.product.dto.CategoryResponse;
import java.util.List;
import java.util.UUID;

public interface ICategoryService {
    
    // 1. Create
    CategoryResponse createCategory(CategoryRequest request);

    // 2. Get All as Tree (Nested JSON for UI Menu)
    List<CategoryResponse> getCategoryTree(UUID merchantId);

    // 3. Get Flat List (Dropdowns ke liye fast hota hai)
    List<CategoryResponse> getAllCategoriesFlat(UUID merchantId);

    // 4. Update & Toggle
    CategoryResponse updateCategory(UUID id, CategoryRequest request);

    CategoryResponse toggleCategoryStatus(UUID id);
}