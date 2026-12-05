package in.maithilart.user.dto;

import java.util.List;

import jakarta.validation.constraints.Size;

public class UserProfileRequest {

	@Size(max = 120, message = "Full name must not exceed 120 characters")
	private String fullName;
	@Size(max = 180, message = "Email must not exceed 180 characters")
	private String email;
	@Size(max = 20, message = "Phone number must not exceed 20 characters")
	private String phoneNumber;
	@Size(max = 20, message = "Maximum 20 saved addresses allowed")
	private List<@Size(max = 250, message = "Each address must not exceed 250 characters") String> addresses;
	@Size(max = 250, message = "Bio must not exceed 250 characters")
	private String bio;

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

	public List<String> getAddress() {
		return addresses;
	}

	public void setAddresses(List<String> addresses) {
		this.addresses = addresses;
	}

	public String getBio() {
		return bio;
	}

	public void setBio(String bio) {
		this.bio = bio;
	}

}
