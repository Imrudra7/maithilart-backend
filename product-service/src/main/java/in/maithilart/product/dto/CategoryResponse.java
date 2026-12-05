package in.maithilart.product.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class CategoryResponse {
    
    private UUID id;
    private String name;
    private String slug;
    private Integer level;
    private UUID parentId;
    private UUID merchantId;
    private boolean isActive;
    
    // 🔥 Nested Children List (Tree Structure ke liye)
    private List<CategoryResponse> children = new ArrayList<>();

    // Getters & Setters
    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getSlug() { return slug; }
    public void setSlug(String slug) { this.slug = slug; }

    public UUID getParentId() { return parentId; }
    public void setParentId(UUID parentId) { this.parentId = parentId; }

    public UUID getMerchantId() { return merchantId; }
    public void setMerchantId(UUID merchantId) { this.merchantId = merchantId; }

    public Integer getLevel() {
		return level;
	}
	public void setLevel(Integer level) {
		this.level = level;
	}
	public boolean isActive() { return isActive; }
    public void setActive(boolean active) { isActive = active; }

    public List<CategoryResponse> getChildren() { return children; }
    public void setChildren(List<CategoryResponse> children) { this.children = children; }
}