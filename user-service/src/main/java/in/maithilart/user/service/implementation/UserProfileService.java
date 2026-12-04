package in.maithilart.user.service.implementation;

import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import in.maithilart.common.annotation.Loggable;
import in.maithilart.common.annotation.TrackExecutionTime;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.exception.MaithilException;
import in.maithilart.user.dto.UserProfileRequest;
import in.maithilart.user.dto.UserProfileResponse;
import in.maithilart.user.entity.UserProfile;
import in.maithilart.user.mapper.UserProfileMapper;
import in.maithilart.user.repository.UserProfileRepository;
import in.maithilart.user.service.IUserProfileService;
import in.maithilart.user.util.UserEventBridge;

@Service
public class UserProfileService implements IUserProfileService {

	private final UserProfileRepository userProfileRepository;
	private final UserProfileMapper profileMapper;
	private final UserEventBridge userEventBridge;

	public UserProfileService(
			UserProfileRepository userProfileRepository,
			UserProfileMapper profileMapper,
			UserEventBridge userEventBridge) {
		this.userProfileRepository = userProfileRepository;
		this.profileMapper = profileMapper;
		this.userEventBridge = userEventBridge;
	}

	@TrackExecutionTime(warnIfGreaterThan = 20)
	@Override
	@Transactional
	public UserProfileResponse updateProfile(String userId, UserProfileRequest updatedData) {

		UserProfile profile = userProfileRepository.findById(UUID.fromString(userId))
				.orElseThrow(() -> new MaithilException(MaithilConstants.INVALID_DATA, "Profile not found"));

		if (null != updatedData.getFullName())
			profile.setFullName(updatedData.getFullName());
		/*if (null != updatedData.getEmail())
			profile.setEmail(updatedData.getEmail()); Email Cant be changed...*/ 
		if (null != updatedData.getPhoneNumber() && !updatedData.getPhoneNumber().isBlank())
			profile.setPhoneNumber(updatedData.getPhoneNumber());
		if (null != updatedData.getAddress())
			profile.setAddress(updatedData.getAddress());
		if (null != updatedData.getBio())
			profile.setBio(updatedData.getBio());
		profile.setUpdatedAt(Instant.now());
		UserProfile updatedProfile = userProfileRepository.save(profile);

		UserProfileResponse response = profileMapper.toResponse(updatedProfile);
		userEventBridge.publishProfileUpdated(response);
		return response;
	}

	@Loggable
	@TrackExecutionTime(warnIfGreaterThan = 10)
	@Override
	public UserProfileResponse getUserById(UUID id) {
		UserProfile profile = userProfileRepository.findById(id)
				.orElseThrow(() -> new MaithilException(MaithilConstants.INVALID_DATA, "Profile not found"));
		return profileMapper.toResponse(profile);
	}

	@TrackExecutionTime
	@Override
	public UserProfileResponse getProfile(String userId) {

		return getUserById(UUID.fromString(userId));
	}

}
