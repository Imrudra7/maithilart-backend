package in.maithilart.product.entity;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "merchant_details", schema = "product")
public class MerchantDetails {

    @Id
    private UUID merchantId; // Core Merchant ki ID hi yahan Primary Key hogi

    @OneToOne
    @MapsId
    @JoinColumn(name = "merchant_id")
    private Merchant merchant;

    private String bio;
    
    @Column(name = "profile_image_url")
    private String profileImageUrl; // Cloudinary URL yahan save hoga

    private String location;
    
    @Column(name = "contact_number")
    private String contactNumber;

	public UUID getMerchantId() {
		return merchantId;
	}

	public void setMerchantId(UUID merchantId) {
		this.merchantId = merchantId;
	}

	public Merchant getMerchant() {
		return merchant;
	}

	public void setMerchant(Merchant merchant) {
		this.merchant = merchant;
	}

	public String getBio() {
		return bio;
	}

	public void setBio(String bio) {
		this.bio = bio;
	}

	public String getProfileImageUrl() {
		return profileImageUrl;
	}

	public void setProfileImageUrl(String profileImageUrl) {
		this.profileImageUrl = profileImageUrl;
	}

	public String getLocation() {
		return location;
	}

	public void setLocation(String location) {
		this.location = location;
	}

	public String getContactNumber() {
		return contactNumber;
	}

	public void setContactNumber(String contactNumber) {
		this.contactNumber = contactNumber;
	}

    
}