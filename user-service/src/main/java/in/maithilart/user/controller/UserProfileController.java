package in.maithilart.user.controller;

import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.exception.MaithilException;
import in.maithilart.common.security.MaithilPrincipal;
import in.maithilart.user.dto.UserProfileRequest;
import in.maithilart.user.dto.UserProfileResponse;
import in.maithilart.user.service.IUserProfileService;
import in.maithilart.user.utils.UserCurrentUserProvider;
import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/user/api/profile")
public class UserProfileController {

	private final IUserProfileService profileService;
	private final UserCurrentUserProvider currentUserProvider;

	public UserProfileController(IUserProfileService profileService, UserCurrentUserProvider currentUserProvider) {
		this.profileService = profileService;
		this.currentUserProvider = currentUserProvider;
	}

	@GetMapping
	@PreAuthorize("hasAnyRole('USER', 'ADMIN')")
	public ResponseEntity<MaithilResponse<UserProfileResponse>> getMyProfile() {
		MaithilPrincipal principal = currentUserProvider.getCurrentUser();
		UserProfileResponse profile = profileService.getProfile(principal.getUserId());
		if (null == profile) {
			throw new MaithilException(MaithilConstants.PROFILE_NOT_FOUND, MaithilConstants.PROFILE_NOT_FOUND_MESSAGE);
		}
		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.PROFILE_FETCHED,
				MaithilConstants.PROFILE_FETCHED_MESSAGE, profile));
	}

	@PutMapping
	@PreAuthorize("hasRole('USER')")
	public ResponseEntity<MaithilResponse<UserProfileResponse>> updateProfile(@Valid @RequestBody UserProfileRequest updatedData) {
		MaithilPrincipal principal = currentUserProvider.getCurrentUser();
		UserProfileResponse profile = profileService.updateProfile(principal.getUserId(), updatedData);

		Map<String, String> notification = Map.of(MaithilConstants.TYPE, MaithilConstants.SUCCESS,
				MaithilConstants.ACTION, MaithilConstants.SHOW_TOAST, MaithilConstants.TITLE,
				MaithilConstants.PROFILE_UPDATED_MESSAGE);

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.PROFILE_UPDATED,
				MaithilConstants.PROFILE_UPDATED_MESSAGE, profile, notification));
	}

	@GetMapping("/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<MaithilResponse<UserProfileResponse>> getUserById(@PathVariable UUID id) {

		UserProfileResponse profile = profileService.getUserById(id);

		return ResponseEntity.ok(
				MaithilResponse.success(MaithilConstants.USER_FETCHED, MaithilConstants.USER_FETCHED_MESSAGE, profile));
	}
	
	@GetMapping("/internal/{id}")
	public ResponseEntity<MaithilResponse<UserProfileResponse>> getUserByIdInternal(@PathVariable UUID id) {

		UserProfileResponse profile = profileService.getUserById(id);

		return ResponseEntity.ok(
				MaithilResponse.success(MaithilConstants.USER_FETCHED, MaithilConstants.USER_FETCHED_MESSAGE, profile));
	}
}