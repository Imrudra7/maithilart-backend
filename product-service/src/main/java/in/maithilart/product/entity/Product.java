package in.maithilart.product.entity;

import in.maithilart.product.entity.enums.ProductType;
import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "products", schema = "product")
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    // 🔥 Logical Reference to Category (Performance Rule)
    // Hamesha Leaf Category ID hogi
    @Column(name = "category_id", nullable = false)
    private UUID categoryId;

    // 🔥 Logical Reference to Merchant
    @Column(name = "merchant_id", nullable = false)
    private UUID merchantId;

    @Column(nullable = false)
    private String name;
    @Column(unique = true, nullable = false)
    private String slug;
    @Column(columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "product_type", nullable = false)
    private ProductType type; // PHYSICAL, SERVICE, DIGITAL

    // 🔥 MAGIC COLUMN: Generic Attributes (JSONB)
    // Example: {"brand": "Nike", "material": "Cotton", "origin": "India"}
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "attributes", columnDefinition = "jsonb")
    private Map<String, Object> attributes;

    @Column(name = "image_url")
    private String imageUrl;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "image_urls", columnDefinition = "jsonb")
    private List<String> imageUrls;

    @Column(name = "is_active")
    private boolean isActive = true;

    // Variants ke liye Relation zaroori hai (Composition)
    // Product delete -> Variants delete
    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    @org.hibernate.annotations.BatchSize(size = 20) 
    private List<ProductVariant> variants;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Instant updatedAt;

	public UUID getId() {
		return id;
	}

//	public void setId(UUID id) {
//		this.id = id;
//	}

	public UUID getCategoryId() {
		return categoryId;
	}

	public void setCategoryId(UUID categoryId) {
		this.categoryId = categoryId;
	}

	public UUID getMerchantId() {
		return merchantId;
	}

	public void setMerchantId(UUID merchantId) {
		this.merchantId = merchantId;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public ProductType getType() {
		return type;
	}

	public void setType(ProductType type) {
		this.type = type;
	}

	public Map<String, Object> getAttributes() {
		return attributes;
	}

	public void setAttributes(Map<String, Object> attributes) {
		this.attributes = attributes;
	}

	public String getImageUrl() {
		return imageUrl;
	}

	public void setImageUrl(String imageUrl) {
		this.imageUrl = imageUrl;
	}

	public List<String> getImageUrls() {
		return imageUrls;
	}

	public void setImageUrls(List<String> imageUrls) {
		this.imageUrls = imageUrls;
	}

	public boolean isActive() {
		return isActive;
	}

	public void setActive(boolean isActive) {
		this.isActive = isActive;
	}

	public List<ProductVariant> getVariants() {
		return variants;
	}

	public void setVariants(List<ProductVariant> variants) {
		this.variants = variants;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(Instant createdAt) {
		this.createdAt = createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	public void setUpdatedAt(Instant updatedAt) {
		this.updatedAt = updatedAt;
	}
	public String getSlug() {
		return slug;
	}
	@PrePersist
	@PreUpdate
	public void generateSlug() {
	    if (this.name != null && (this.slug == null || this.slug.isEmpty())) {
	        this.slug = this.name.toLowerCase()
	            .replaceAll("[^a-z0-9\\s]", "") // Special characters hatao
	            .replaceAll("\\s+", "-")         // Spaces ko hyphen (-) banao
	            .trim();
	        
	        // Agar unique constraint fail hone ka darr ho, toh timestamp ya random string jod sakte ho
	         this.slug += "-" + UUID.randomUUID().toString().substring(0, 5);
	    }
	}
    
}