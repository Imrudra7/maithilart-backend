package in.maithilart.product.dto;

import java.time.Instant;
import java.util.UUID;

public class MerchantResponse {
    
    private UUID id;
    private String name;
    private String merchantCode; // Generated Code
    private String profileImageUrl;
    private boolean isActive;
    private Instant createdAt;
	private String location;

    // Getters & Setters
    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getMerchantCode() { return merchantCode; }
    public void setMerchantCode(String merchantCode) { this.merchantCode = merchantCode; }

    public boolean isActive() { return isActive; }
    public void setActive(boolean active) { isActive = active; }

    public Instant getCreatedAt() { return createdAt; }
    
    public String getProfileImageUrl() {
		return profileImageUrl;
	}
	public String getLocation() {
		return location;
	}
	public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
	public void setProfileImageUrl(String profileImageUrl) {
		this.profileImageUrl=profileImageUrl;
		
	}
	public void setLocation(String location) {

		this.location = location;;
		
	}
}