package in.maithilart.user.service.implementation;

import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import in.maithilart.common.annotation.Loggable;
import in.maithilart.common.annotation.TrackExecutionTime;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.exception.MaithilException;
import in.maithilart.common.security.MaithilPrincipal;
import in.maithilart.user.dto.UserProfileRequest;
import in.maithilart.user.dto.UserProfileResponse;
import in.maithilart.user.entity.UserProfile;
import in.maithilart.user.mapper.UserProfileMapper;
import in.maithilart.user.repository.UserProfileRepository;
import in.maithilart.user.service.IUserProfileService;
import in.maithilart.user.util.UserEventBridge;
import in.maithilart.user.utils.UserCurrentUserProvider;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

@Service
public class UserProfileService implements IUserProfileService {

	private static final Logger log = LoggerFactory.getLogger(UserProfileService.class);
	private static final Pattern UNSAFE_HTML_PATTERN = Pattern.compile(
			"(?i)<\\s*/?\\s*(script|img|iframe|svg|object|embed|style|link|meta|body)[^>]*>|on\\w+\\s*=|javascript:");

	private void validateSafeText(String field, String value) {
		if (value == null) {
			return;
		}
		if (UNSAFE_HTML_PATTERN.matcher(value).find()) {
			throw new MaithilException(MaithilConstants.INVALID_DATA,
					"Invalid characters or markup detected in " + field);
		}
	}

	private final UserProfileRepository userProfileRepository;
	private final UserProfileMapper profileMapper;
	private final UserEventBridge userEventBridge;
	private final UserCurrentUserProvider currentUserProvider;

	@PersistenceContext
	private EntityManager entityManager;

	public UserProfileService(
			UserProfileRepository userProfileRepository,
			UserProfileMapper profileMapper,
			UserEventBridge userEventBridge,
			UserCurrentUserProvider currentUserProvider) {
		this.userProfileRepository = userProfileRepository;
		this.profileMapper = profileMapper;
		this.userEventBridge = userEventBridge;
		this.currentUserProvider = currentUserProvider;
	}

	private void acquireUserProfileLock(UUID uid) {
		if (entityManager == null || uid == null) {
			return;
		}
		try {
			entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtext(:lockKey))")
					.setParameter("lockKey", "user-profile:" + uid)
					.getSingleResult();
		} catch (Exception ex) {
			log.debug("Advisory user-profile lock skipped: {}", ex.getMessage());
		}
	}

	private UserProfile findOrProvisionProfile(UUID uid, UserProfileRequest fallbackRequest) {
		return userProfileRepository.findById(uid).orElseGet(() -> {
			acquireUserProfileLock(uid);
			return userProfileRepository.findById(uid).orElseGet(() -> {
				MaithilPrincipal principal = currentUserProvider.getCurrentUser();
				String email = principal != null && principal.getEmail() != null && !principal.getEmail().isBlank()
						? principal.getEmail().trim()
						: (fallbackRequest != null && fallbackRequest.getEmail() != null && !fallbackRequest.getEmail().isBlank()
								? fallbackRequest.getEmail().trim()
								: null);
				if (email == null) {
					throw new MaithilException(MaithilConstants.INVALID_DATA, "Profile not found");
				}
				String fullName = principal != null && principal.getFullName() != null && !principal.getFullName().isBlank()
						? principal.getFullName().trim()
						: (fallbackRequest != null && fallbackRequest.getFullName() != null && !fallbackRequest.getFullName().isBlank()
								? fallbackRequest.getFullName().trim()
								: "Customer");
				UserProfile created = new UserProfile();
				created.setId(uid);
				created.setEmail(email);
				created.setFullName(fullName);
				created.setCreatedAt(Instant.now());
				return userProfileRepository.save(created);
			});
		});
	}

	@TrackExecutionTime(warnIfGreaterThan = 20)
	@Override
	@Transactional
	public UserProfileResponse updateProfile(String userId, UserProfileRequest updatedData) {

		validateSafeText("fullName", updatedData.getFullName());
		validateSafeText("phoneNumber", updatedData.getPhoneNumber());
		validateSafeText("bio", updatedData.getBio());
		if (updatedData.getAddress() != null) {
			for (String addr : updatedData.getAddress()) {
				validateSafeText("address", addr);
			}
		}

		UserProfile profile = findOrProvisionProfile(UUID.fromString(userId), updatedData);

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
	@Transactional
	public UserProfileResponse getProfile(String userId) {
		UserProfile profile = findOrProvisionProfile(UUID.fromString(userId), null);
		return profileMapper.toResponse(profile);
	}

}
