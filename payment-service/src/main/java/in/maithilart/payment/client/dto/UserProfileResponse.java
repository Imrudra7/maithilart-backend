package in.maithilart.payment.client.dto;


import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class UserProfileResponse {

	private UUID id;
    private String fullName;
    private String email;
    private String phoneNumber;
    private List<String> addresses;
    private String profilePhotoUrl;
    private Instant createdAt;
    private Instant updatedAt;
    private Map<String, String> notification;
    private String bio;

	public UUID getId() {
		return id;
	}
	public void setId(UUID id) {
		this.id = id;
	}
	public String getFullName() {
		return fullName;
	}
	public void setFullName(String fullName) {
		this.fullName = fullName;
	}
	public String getEmail() {
		return email;
	}
	public void setEmail(String email) {
		this.email = email;
	}
	public String getPhoneNumber() {
		return phoneNumber;
	}
	public void setPhoneNumber(String phoneNumber) {
		this.phoneNumber = phoneNumber;
	}
	public List<String> getAddresses() {
		return addresses;
	}
	public void setAddresses(List<String> addresses) {
		this.addresses = addresses;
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
	public Map<String, String> getNotification() {
		return notification;
	}
	public void setNotification(Map<String, String> notification) {
		this.notification = notification;
	}
	
	public String getProfilePhotoUrl() {
		return profilePhotoUrl;
	}
	public void setProfilePhotoUrl(String profilePhotoUrl) {
		this.profilePhotoUrl = profilePhotoUrl;
	}
	@Override
	public String toString() {
		return "UserProfileResponse [" + (id != null ? "id=" + id + ", " : "")
				+ (fullName != null ? "fullName=" + fullName + ", " : "")
				+ (email != null ? "email=" + email + ", " : "")
				+ (phoneNumber != null ? "phoneNumber=" + phoneNumber + ", " : "")
				+ (addresses != null ? "addresses=" + addresses + ", " : "")
				+ (profilePhotoUrl != null ? "profilePhotoUrl=" + profilePhotoUrl + ", " : "")
				+ (createdAt != null ? "createdAt=" + createdAt + ", " : "")
				+ (updatedAt != null ? "updatedAt=" + updatedAt + ", " : "")
				+ (notification != null ? "notification=" + notification : "") + "]";
	}
	public String getBio() {
		return bio;
	}
	public void setBio(String bio) {
		this.bio = bio;
	}
	
    
}
