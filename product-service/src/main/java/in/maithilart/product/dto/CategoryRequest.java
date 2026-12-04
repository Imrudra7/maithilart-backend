package in.maithilart.product.dto;

import java.util.UUID;

public class CategoryRequest {
    
    private String name;
    private UUID parentId;   // Nullable (Agar Root category hai)
    private UUID merchantId; // Nullable (Agar System category hai)

    // Getters & Setters
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public UUID getParentId() { return parentId; }
    public void setParentId(UUID parentId) { this.parentId = parentId; }

    public UUID getMerchantId() { return merchantId; }
    public void setMerchantId(UUID merchantId) { this.merchantId = merchantId; }
}