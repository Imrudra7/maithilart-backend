package in.maithilart.user.service;

import java.util.UUID;

import in.maithilart.user.dto.UserProfileRequest;
import in.maithilart.user.dto.UserProfileResponse;

public interface IUserProfileService {

	UserProfileResponse updateProfile(String userId, UserProfileRequest updatedData);

	UserProfileResponse getUserById(UUID id);

	UserProfileResponse getProfile(String userId);

}
