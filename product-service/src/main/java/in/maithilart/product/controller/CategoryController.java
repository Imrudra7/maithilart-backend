package in.maithilart.product.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.product.dto.CategoryRequest;
import in.maithilart.product.dto.CategoryResponse;
import in.maithilart.product.service.ICategoryService;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/product/api")
public class CategoryController {

    private final ICategoryService categoryService;

    public CategoryController(ICategoryService categoryService) {
        this.categoryService = categoryService;
    }

    // 1. Create Category
    @PostMapping("/admin/category/create")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<MaithilResponse<CategoryResponse>> createCategory(
            @Valid @RequestBody CategoryRequest request) {

        return ResponseEntity.ok(
                MaithilResponse.success(
                        MaithilConstants.CATEGORY_CREATED,
                        MaithilConstants.CATEGORY_CREATED_MESSAGE,
                        categoryService.createCategory(request)
                )
        );
    }

    // 2. Get Tree (For Menu/Sidebar)
    @GetMapping("/public/category/tree")
    public ResponseEntity<MaithilResponse<List<CategoryResponse>>> getCategoryTree(
            @RequestParam(required = false) UUID merchantId) {

        return ResponseEntity.ok(
                MaithilResponse.success(
                        MaithilConstants.CATEGORY_TREE_FETCHED,
                        MaithilConstants.CATEGORY_TREE_FETCHED_MESSAGE,
                        categoryService.getCategoryTree(merchantId)
                )
        );
    }

    // 3. Get Flat List (For Dropdowns)
    @GetMapping("/public/category/list")
    public ResponseEntity<MaithilResponse<List<CategoryResponse>>> getCategoryList(
            @RequestParam(required = false) UUID merchantId) {

        return ResponseEntity.ok(
                MaithilResponse.success(
                        MaithilConstants.CATEGORIES_FETCHED,
                        MaithilConstants.CATEGORIES_FETCHED_MESSAGE,
                        categoryService.getAllCategoriesFlat(merchantId)
                )
        );
    }

    // 4. Update Category
    @PutMapping("/admin/category/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<MaithilResponse<CategoryResponse>> updateCategory(
            @PathVariable UUID id,
            @Valid @RequestBody CategoryRequest request) {

        return ResponseEntity.ok(
                MaithilResponse.success(
                        MaithilConstants.CATEGORY_CREATED,
                        "Category updated successfully",
                        categoryService.updateCategory(id, request)
                )
        );
    }

    // 5. Toggle Category Active Status
    @PatchMapping("/admin/category/{id}/toggle-status")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<MaithilResponse<CategoryResponse>> toggleCategoryStatus(@PathVariable UUID id) {
        return ResponseEntity.ok(
                MaithilResponse.success(
                        MaithilConstants.CATEGORIES_FETCHED,
                        "Category status updated successfully",
                        categoryService.toggleCategoryStatus(id)
                )
        );
    }
}