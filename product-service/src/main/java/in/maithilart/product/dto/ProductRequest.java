package in.maithilart.product.dto;

import in.maithilart.product.entity.enums.ProductType;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class ProductRequest {

    private String name;
    private String description;
    private UUID categoryId; // Only ID reference
    private UUID merchantId; // Only ID reference
    private ProductType type; // PHYSICAL, SERVICE, DIGITAL
    private Map<String, Object> attributes; // JSONB: Brand, Material, etc.
    private String imageUrl;
    private List<String> imageUrls;
    
    // Aggregate Root logic: Hum product ke sath hi variants create karenge
    private List<ProductVariantRequest> variants;

    // Constructors
    public ProductRequest() {}

    // Getters and Setters
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public UUID getCategoryId() { return categoryId; }
    public void setCategoryId(UUID categoryId) { this.categoryId = categoryId; }

    public UUID getMerchantId() { return merchantId; }
    public void setMerchantId(UUID merchantId) { this.merchantId = merchantId; }

    public ProductType getType() { return type; }
    public void setType(ProductType type) { this.type = type; }

    public Map<String, Object> getAttributes() { return attributes; }
    public void setAttributes(Map<String, Object> attributes) { this.attributes = attributes; }

    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }

    public List<String> getImageUrls() { return imageUrls; }
    public void setImageUrls(List<String> imageUrls) { this.imageUrls = imageUrls; }

    public List<ProductVariantRequest> getVariants() { return variants; }
    public void setVariants(List<ProductVariantRequest> variants) { this.variants = variants; }
}