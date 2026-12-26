package in.maithilart.auth.controller;

import in.maithilart.auth.dto.ForgotPasswordRequest;
import in.maithilart.auth.dto.GoogleOAuthRequest;
import in.maithilart.auth.dto.LoginRequest;
import in.maithilart.auth.dto.LoginResponse;
import in.maithilart.auth.dto.RegisterRequest;
import in.maithilart.auth.dto.RegisterResponse;
import in.maithilart.auth.dto.ResetPasswordRequest;
import in.maithilart.auth.entity.User;
import in.maithilart.auth.exception.PasswordResetRateLimitException;
import in.maithilart.auth.service.IAuthService;
import in.maithilart.auth.service.IUserService;
import in.maithilart.auth.service.OAuthService;
import in.maithilart.auth.service.PasswordResetService;
import in.maithilart.common.annotation.Audit;

import in.maithilart.common.annotation.PublishMaithilEvent;
import in.maithilart.common.constants.MaithilConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;

import in.maithilart.auth.config.AuthCookieProperties;
import in.maithilart.auth.service.TurnstileService;

@RestController
@RequestMapping("/auth")
public class AuthController {
	private static final Logger log = LoggerFactory.getLogger(AuthController.class);

	private final IAuthService authService;
	private final IUserService userService;
	private final AuthCookieProperties authCookieProperties;
	private final PasswordResetService passwordResetService;
	private final OAuthService oauthService;
	private final TurnstileService turnstileService;

	public AuthController(IAuthService authService, IUserService userService,
			AuthCookieProperties authCookieProperties, PasswordResetService passwordResetService,
			OAuthService oauthService, TurnstileService turnstileService) {
		this.authService = authService;
		this.userService = userService;
		this.authCookieProperties = authCookieProperties;
		this.passwordResetService = passwordResetService;
		this.oauthService = oauthService;
		this.turnstileService = turnstileService;
	}

	@PublishMaithilEvent(eventType = MaithilConstants.USER_CREATED, entityType = "USER", entityIdField = "userId")
	@PostMapping("/register")
	public ResponseEntity<?> register(@Valid @RequestBody RegisterRequest request) {
		if (!turnstileService.verify(request.getTurnstileToken(), null)) {
			return ResponseEntity.badRequest().body(Map.of("error", "TURNSTILE_FAILED", "message",
					"Bot verification failed. Please complete the Turnstile check."));
		}

		RegisterResponse response = authService.register(request);
		return ResponseEntity.status(HttpStatus.CREATED).body(response);
	}
	@PostMapping("/login")
	public ResponseEntity<?> userLogin(@RequestBody LoginRequest request) {
		log.debug("User login attempt");
		return internalLogin(request, "USER");
	}

	@PostMapping("/admin/login")
	public ResponseEntity<?> adminLogin(@RequestBody LoginRequest request) {
		log.debug("Admin login attempt");
		return internalLogin(request, "ADMIN");
	}

	private ResponseEntity<?> internalLogin(LoginRequest request, String requiredRole) {
		log.debug("Processing login for role={}", requiredRole);
		if (!turnstileService.verify(request.getTurnstileToken(), null)) {
			return ResponseEntity.badRequest().body(Map.of("error", "TURNSTILE_FAILED", "message",
					"Bot verification failed. Please complete the Turnstile check."));
		}

		LoginResponse response = authService.login(request);
		log.debug("Login roles resolved for role={}", requiredRole);
		Set<String> roles = response.getRoles();

		if (!roles.contains(requiredRole)) {
			return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "ACCESS_DENIED", "message",
					"Bhai, is area mein " + requiredRole + " hi allowed hain!"));
		}
		ResponseCookie accessCookie = authCookieProperties.accessToken(response.getAccessToken());
		ResponseCookie refreshCookie = authCookieProperties.refreshToken(response.getRefreshToken());

		return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, accessCookie.toString())
				.header(HttpHeaders.SET_COOKIE, refreshCookie.toString())
				.body(Map.of("status", "success", "roles", roles, "message", "Login Successful"));

	}

	@GetMapping("/api/secure")
	public String secure() {
		return "You are authenticated";
	}

	@Audit(action = "USER_PROFILE_FETCHED", entityType = "USER", entityIdField = "id")
	@GetMapping("/me")
	public ResponseEntity<?> getCurrentUser(HttpServletRequest request) {
		String userId = request.getHeader("X-User-Id");

		// 2. DB se user ki fresh details lana
		User user = userService.findById(UUID.fromString(userId));

		// 3. Response bhejo (Same as LoginResponse format)
		Map<String, Object> response = new HashMap<>();
		response.put("id", user.getId());
		response.put("fullName", user.getFullName());
		response.put("email", user.getEmail());
		response.put("roles", user.getRoles().stream().map(Enum::name).collect(Collectors.toSet()));

		return ResponseEntity.ok(response);
	}

	@PostMapping("/forgot-password")
	public ResponseEntity<Map<String, Object>> forgotPassword(
			@Valid @RequestBody ForgotPasswordRequest request,
			HttpServletRequest httpRequest) {
		String forwardedFor = httpRequest.getHeader("X-Forwarded-For");
		String clientIp = (forwardedFor != null && !forwardedFor.isBlank())
				? forwardedFor.split(",")[0].trim()
				: httpRequest.getRemoteAddr();
		try {
			passwordResetService.requestPasswordReset(request.getEmail(), clientIp);
		} catch (PasswordResetRateLimitException ex) {
			return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(Map.of(
					"status", "error",
					"code", "RATE_LIMIT_EXCEEDED",
					"message", ex.getMessage()
			));
		}
		return ResponseEntity.ok(Map.of(
				"status", "success",
				"message", "If an account exists for this email, a password reset link has been sent."
		));
	}

	@GetMapping("/reset-password/validate")
	public ResponseEntity<Map<String, Object>> validateResetToken(@RequestParam("token") String token) {
		boolean valid = passwordResetService.isTokenValid(token);
		return ResponseEntity.ok(Map.of("valid", valid));
	}

	@PostMapping("/reset-password")
	public ResponseEntity<Map<String, Object>> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
		passwordResetService.resetPassword(request.getToken(), request.getNewPassword(), request.isLogoutAllDevices());
		return ResponseEntity.ok(Map.of(
				"status", "success",
				"message", "Password has been reset successfully. Please sign in with your new password."
		));
	}

	@PostMapping("/oauth/google")
	public ResponseEntity<?> googleOAuthLogin(@Valid @RequestBody GoogleOAuthRequest request) {
		OAuthService.OAuthLoginResult result = oauthService.authenticateWithGoogle(request.getCredential());
		LoginResponse response = result.loginResponse();
		Set<String> roles = response.getRoles();

		ResponseCookie accessCookie = authCookieProperties.accessToken(response.getAccessToken());
		ResponseCookie refreshCookie = authCookieProperties.refreshToken(response.getRefreshToken());

		String message = result.linkedExistingAccount()
				? "Google account linked to your existing MaithilHaat account. Signed in!"
				: (result.newUser() ? "Welcome to MaithilHaat! Account created with Google." : "Signed in with Google");

		return ResponseEntity.ok()
				.header(HttpHeaders.SET_COOKIE, accessCookie.toString())
				.header(HttpHeaders.SET_COOKIE, refreshCookie.toString())
				.body(Map.of(
						"status", "success",
						"roles", roles,
						"message", message,
						"linkedExistingAccount", result.linkedExistingAccount(),
						"newUser", result.newUser()
				));
	}

	@PostMapping("/admin/oauth/google")
	public ResponseEntity<?> adminGoogleOAuthLogin(@Valid @RequestBody GoogleOAuthRequest request) {
		OAuthService.OAuthLoginResult result = oauthService.authenticateAdminWithGoogle(request.getCredential());
		LoginResponse response = result.loginResponse();
		Set<String> roles = response.getRoles();

		ResponseCookie accessCookie = authCookieProperties.accessToken(response.getAccessToken());
		ResponseCookie refreshCookie = authCookieProperties.refreshToken(response.getRefreshToken());

		return ResponseEntity.ok()
				.header(HttpHeaders.SET_COOKIE, accessCookie.toString())
				.header(HttpHeaders.SET_COOKIE, refreshCookie.toString())
				.body(Map.of(
						"status", "success",
						"roles", roles,
						"message", "Signed in to HaatManager with Google",
						"linkedExistingAccount", result.linkedExistingAccount()
				));
	}

}
