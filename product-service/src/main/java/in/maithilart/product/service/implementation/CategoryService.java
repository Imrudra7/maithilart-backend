package in.maithilart.product.service.implementation;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.exception.MaithilException;
import in.maithilart.product.cache.CategoryCacheManager;
import in.maithilart.product.dto.CategoryRequest;
import in.maithilart.product.dto.CategoryResponse;
import in.maithilart.product.entity.Category;
import in.maithilart.product.repository.CategoryRepository;
import in.maithilart.product.service.ICategoryService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class CategoryService implements ICategoryService {
	
	/*
     * 💡 NOTE ON ECOMMERCE LEVELING:
     * - Level 0: Global context (Electronics, Paintings, Fashion)
     * - Level 1: Sub-category (Mobiles, Paper Art, Men's Wear)
     * - Level 2: Leaf/Product context (Android, Madhubani Art, Shirts)
     * * Advice:
     * - Quick Commerce (Blinkit): Stop at Level 1.
     * - Niche Art (Maithil Art): Level 2 or 3 is best for deep filtering.
     * - Marketplace (Amazon): Level 4-5 is common.
     * * Flexibility: mapping products to Level 0 is allowed if your UI supports it.
     */

    private final CategoryRepository categoryRepository;
    private final CategoryCacheManager categoryCacheManager;


    public CategoryService(CategoryRepository categoryRepository, CategoryCacheManager categoryCacheManager) {
        this.categoryRepository = categoryRepository;
		this.categoryCacheManager = categoryCacheManager;
    }

    @Transactional
    @Override
    public CategoryResponse createCategory(CategoryRequest request) {
        Category category = new Category();
        category.setName(request.getName());
        category.setMerchantId(request.getMerchantId());
        category.setSlug(generateSlug(request.getName()));

        if (request.getParentId() == null) {
            category.setParentId(null);
            category.setLevel(0);
        } else {
            Category parent = categoryRepository.findById(request.getParentId())
                .orElseThrow(() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND, "Parent category not found"));
            
            category.setParentId(parent.getId());
            category.setLevel(parent.getLevel() + 1);
        }

        // ⚠️ Safety Check: Agar Level 5 se upar ja rha hai to log ya warn kar sakte ho
        if(category.getLevel() > 3) {
            // Sirf ek warning ya notification system ke liye
            System.out.println("Warning: Deep hierarchy detected for " + category.getName());
        }

        Category saved = categoryRepository.save(category);
        CategoryResponse response =  mapToResponse(saved);
        
        categoryCacheManager.put(response);
        categoryCacheManager.evictAllLists(saved.getMerchantId());
        return response;
    }

    // Helper: Level ko bhi response mein dalo
    private CategoryResponse mapToResponse(Category category) {
        CategoryResponse response = new CategoryResponse();
        response.setId(category.getId());
        response.setName(category.getName());
        response.setSlug(category.getSlug());
        response.setParentId(category.getParentId());
        response.setMerchantId(category.getMerchantId());
        response.setLevel(category.getLevel()); // 👈 CategoryResponse DTO mein ye field add kar lena
        response.setActive(category.isActive());
        response.setChildren(new ArrayList<>());
        return response;
    }

    @Transactional
    @Override
    public CategoryResponse updateCategory(UUID id, CategoryRequest request) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND,
                        "Category not found with ID: " + id));

        UUID previousMerchantId = category.getMerchantId();

        if (request.getName() != null && !request.getName().isBlank()) {
            String trimmed = request.getName().trim();
            if (!trimmed.equals(category.getName())) {
                category.setName(trimmed);
                category.setSlug(generateSlug(trimmed));
            }
        }

        if (request.getParentId() == null) {
            category.setParentId(null);
            category.setLevel(0);
        } else {
            if (request.getParentId().equals(id)) {
                throw new MaithilException(MaithilConstants.FAILED_STATUS, "Category cannot be its own parent");
            }
            Category parent = categoryRepository.findById(request.getParentId())
                    .orElseThrow(() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND,
                            "Parent category not found"));
            category.setParentId(parent.getId());
            category.setLevel((parent.getLevel() != null ? parent.getLevel() : 0) + 1);
        }

        category.setMerchantId(request.getMerchantId());

        Category saved = categoryRepository.save(category);
        CategoryResponse response = mapToResponse(saved);
        categoryCacheManager.put(response);
        categoryCacheManager.evictAllLists(previousMerchantId);
        categoryCacheManager.evictAllLists(saved.getMerchantId());
        return response;
    }

    @Transactional
    @Override
    public CategoryResponse toggleCategoryStatus(UUID id) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND,
                        "Category not found with ID: " + id));

        category.setActive(!category.isActive());
        Category saved = categoryRepository.save(category);
        CategoryResponse response = mapToResponse(saved);
        categoryCacheManager.put(response);
        categoryCacheManager.evictAllLists(saved.getMerchantId());
        return response;
    }
    private String generateSlug(String name) {
    	String slug = null;
    	if (name != null) {
	        slug = name.toLowerCase()
	            .replaceAll("[^a-z0-9\\s]", "") // Special characters hatao
	            .replaceAll("\\s+", "-")         // Spaces ko hyphen (-) banao
	            .trim();
	        
	        // Agar unique constraint fail hone ka darr ho, toh timestamp ya random string jod sakte ho
	         slug += "-" + UUID.randomUUID().toString().substring(0, 5);
	    }
    	return slug;
	}


	@Override
	public List<CategoryResponse> getAllCategoriesFlat(UUID merchantId) {

	    return categoryCacheManager.getOrLoadFlat(
	            merchantId,
	            () -> (merchantId == null
	                    ? categoryRepository.findAll()
	                    : categoryRepository.findAllByMerchantId(merchantId))
	                    .stream()
	                    .map(this::mapToResponse)
	                    .toList()
	    );
	}
	@Override
	public List<CategoryResponse> getCategoryTree(UUID merchantId) {

	    return categoryCacheManager.getOrLoadTree(merchantId, () -> {

	        List<Category> allCategories =
	                merchantId == null
	                        ? categoryRepository.findAll()
	                        : categoryRepository.findAllByMerchantId(merchantId);

	        List<CategoryResponse> allDtos = allCategories.stream()
	                .map(this::mapToResponse)
	                .toList();

	        Map<UUID, CategoryResponse> map = new HashMap<>();

	        List<CategoryResponse> roots = new ArrayList<>();

	        for (CategoryResponse dto : allDtos) {
	            map.put(dto.getId(), dto);
	        }

	        for (CategoryResponse dto : allDtos) {

	            if (dto.getParentId() == null) {
	                roots.add(dto);
	            } else {

	                CategoryResponse parent = map.get(dto.getParentId());

	                if (parent != null) {
	                    parent.getChildren().add(dto);
	                }
	            }
	        }

	        return roots;
	    });
	}
    
}