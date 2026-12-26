package in.maithilart.auth.service;

import in.maithilart.auth.dto.LoginResponse;
import in.maithilart.auth.entity.Role;
import in.maithilart.auth.entity.User;
import in.maithilart.auth.entity.UserOAuthIdentity;
import in.maithilart.auth.mapper.UserMapper;
import in.maithilart.auth.repository.UserOAuthIdentityRepository;
import in.maithilart.auth.repository.UserRepository;
import in.maithilart.auth.security.JwtService;
import in.maithilart.auth.service.implementation.RefreshTokenService;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.exception.MaithilException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class OAuthService {

    private static final Logger log = LoggerFactory.getLogger(OAuthService.class);
    private static final String PROVIDER_GOOGLE = "GOOGLE";
    private static final String GOOGLE_TOKENINFO_URL = "https://oauth2.googleapis.com/tokeninfo";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final UserOAuthIdentityRepository oauthIdentityRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final OAuthEventBridge oauthEventBridge;
    private final RestTemplate restTemplate;

    @Value("${auth.oauth.google.client-id:}")
    private String googleClientId;

    public OAuthService(
            UserRepository userRepository,
            UserOAuthIdentityRepository oauthIdentityRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            RefreshTokenService refreshTokenService,
            OAuthEventBridge oauthEventBridge) {
        this.userRepository = userRepository;
        this.oauthIdentityRepository = oauthIdentityRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;
        this.oauthEventBridge = oauthEventBridge;

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(5000);
        this.restTemplate = new RestTemplate(factory);
    }

    public record OAuthLoginResult(LoginResponse loginResponse, boolean linkedExistingAccount, boolean newUser) {}

    @Transactional
    public OAuthLoginResult authenticateWithGoogle(String idToken) {
        if (googleClientId == null || googleClientId.isBlank()) {
            throw new MaithilException("OAUTH_NOT_CONFIGURED",
                    "Google Sign-In is not configured on the server yet (missing GOOGLE_CLIENT_ID).");
        }
        if (idToken == null || idToken.isBlank()) {
            throw new MaithilException(MaithilConstants.INVALID_DATA, "Google credential token is required");
        }

        GoogleTokenClaims claims = verifyGoogleIdToken(idToken.trim());

        Instant now = Instant.now();
        boolean linkedExisting = false;
        boolean createdNew = false;

        User user;
        Optional<UserOAuthIdentity> existingIdentityOpt =
                oauthIdentityRepository.findByProviderAndProviderUserId(PROVIDER_GOOGLE, claims.sub());

        if (existingIdentityOpt.isPresent()) {
            UserOAuthIdentity identity = existingIdentityOpt.get();
            user = userRepository.findById(identity.getUserId())
                    .orElseThrow(() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND, "Linked user account not found"));
            identity.setEmail(claims.email());
            if (claims.picture() != null && !claims.picture().isBlank()) {
                identity.setAvatarUrl(claims.picture());
            }
            identity.setLastLoginAt(now);
            oauthIdentityRepository.save(identity);
        } else {
            // Unified Identity: check if an Email/Password account already exists for this verified email
            Optional<User> existingUserOpt = userRepository.findByEmail(claims.email());
            if (existingUserOpt.isPresent()) {
                user = existingUserOpt.get();
                linkedExisting = true;
                log.info("Linking Google OAuth identity to existing email/password userId={}", user.getId());
            } else {
                user = new User();
                user.setEmail(claims.email());
                user.setFullName(resolveFullName(claims.name(), claims.email()));
                user.setPassword(passwordEncoder.encode(generateRandomSecret()));
                user.setRoles(new java.util.HashSet<>(Set.of(Role.USER)));
                user.setEnabled(true);
                user.setAccountLocked(false);
                user.setFailedLoginAttempts(0);
                user.setTermsAcceptedAt(now);
                user = userRepository.save(user);
                createdNew = true;
                log.info("Created new user via Google OAuth userId={}", user.getId());
            }

            UserOAuthIdentity newIdentity = new UserOAuthIdentity();
            newIdentity.setUserId(user.getId());
            newIdentity.setProvider(PROVIDER_GOOGLE);
            newIdentity.setProviderUserId(claims.sub());
            newIdentity.setEmail(claims.email());
            newIdentity.setAvatarUrl(claims.picture());
            newIdentity.setLastLoginAt(now);
            oauthIdentityRepository.save(newIdentity);

            if (createdNew) {
                oauthEventBridge.publishUserCreated(UserMapper.toRegisterResponse(user));
            }
        }

        if (!user.isEnabled()) {
            throw new IllegalStateException("Account disabled");
        }
        if (user.isAccountLocked()) {
            throw new IllegalStateException("Account locked");
        }

        user.setFailedLoginAttempts(0);
        userRepository.save(user);

        Set<String> roles = user.getRoles().stream().map(Enum::name).collect(Collectors.toSet());
        String accessToken = jwtService.generateToken(user.getId().toString(), user.getEmail(), user.getFullName(), roles);
        String refreshToken = refreshTokenService.create(user.getId()).getToken();
        Instant expiresAt = jwtService.getExpiryInstant(accessToken);

        return new OAuthLoginResult(
                new LoginResponse(accessToken, refreshToken, expiresAt, roles),
                linkedExisting,
                createdNew
        );
    }

    /**
     * Strictly for HaatManager Admin Portal:
     * Never auto-registers new accounts; only links/logs in existing ADMIN users.
     */
    @Transactional
    public OAuthLoginResult authenticateAdminWithGoogle(String idToken) {
        if (googleClientId == null || googleClientId.isBlank()) {
            throw new MaithilException("OAUTH_NOT_CONFIGURED",
                    "Google Sign-In is not configured on the server yet (missing GOOGLE_CLIENT_ID).");
        }
        if (idToken == null || idToken.isBlank()) {
            throw new MaithilException(MaithilConstants.INVALID_DATA, "Google credential token is required");
        }

        GoogleTokenClaims claims = verifyGoogleIdToken(idToken.trim());
        Instant now = Instant.now();
        boolean linkedExisting = false;

        User user;
        Optional<UserOAuthIdentity> existingIdentityOpt =
                oauthIdentityRepository.findByProviderAndProviderUserId(PROVIDER_GOOGLE, claims.sub());

        if (existingIdentityOpt.isPresent()) {
            UserOAuthIdentity identity = existingIdentityOpt.get();
            user = userRepository.findById(identity.getUserId())
                    .orElseThrow(() -> new MaithilException("ACCESS_DENIED", "Administrator account not found"));
            if (user.getRoles() == null || !user.getRoles().contains(Role.ADMIN)) {
                throw new MaithilException("ACCESS_DENIED", "This portal is restricted to administrator accounts.");
            }
            identity.setEmail(claims.email());
            if (claims.picture() != null && !claims.picture().isBlank()) {
                identity.setAvatarUrl(claims.picture());
            }
            identity.setLastLoginAt(now);
            oauthIdentityRepository.save(identity);
        } else {
            user = userRepository.findByEmail(claims.email())
                    .orElseThrow(() -> new MaithilException("ACCESS_DENIED",
                            "No administrator account found for this Google email."));
            if (user.getRoles() == null || !user.getRoles().contains(Role.ADMIN)) {
                throw new MaithilException("ACCESS_DENIED", "This portal is restricted to administrator accounts.");
            }
            UserOAuthIdentity newIdentity = new UserOAuthIdentity();
            newIdentity.setUserId(user.getId());
            newIdentity.setProvider(PROVIDER_GOOGLE);
            newIdentity.setProviderUserId(claims.sub());
            newIdentity.setEmail(claims.email());
            newIdentity.setAvatarUrl(claims.picture());
            newIdentity.setLastLoginAt(now);
            oauthIdentityRepository.save(newIdentity);
            linkedExisting = true;
            log.info("Linked Google OAuth identity to existing ADMIN userId={}", user.getId());
        }

        if (!user.isEnabled()) {
            throw new IllegalStateException("Account disabled");
        }
        if (user.isAccountLocked()) {
            throw new IllegalStateException("Account locked");
        }

        user.setFailedLoginAttempts(0);
        userRepository.save(user);

        Set<String> roles = user.getRoles().stream().map(Enum::name).collect(Collectors.toSet());
        String accessToken = jwtService.generateToken(user.getId().toString(), user.getEmail(), user.getFullName(), roles);
        String refreshToken = refreshTokenService.create(user.getId()).getToken();
        Instant expiresAt = jwtService.getExpiryInstant(accessToken);

        return new OAuthLoginResult(
                new LoginResponse(accessToken, refreshToken, expiresAt, roles),
                linkedExisting,
                false
        );
    }

    @SuppressWarnings("unchecked")
    private GoogleTokenClaims verifyGoogleIdToken(String idToken) {
        String url = UriComponentsBuilder.fromUriString(GOOGLE_TOKENINFO_URL)
                .queryParam("id_token", idToken)
                .toUriString();

        Map<String, Object> body;
        try {
            ResponseEntity<Map> response = restTemplate.getForEntity(url, Map.class);
            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                throw new MaithilException(MaithilConstants.INVALID_DATA, "Invalid Google sign-in token");
            }
            body = response.getBody();
        } catch (MaithilException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("Google token verification failed: {}", ex.getMessage());
            throw new MaithilException(MaithilConstants.INVALID_DATA, "Google sign-in verification failed");
        }

        String aud = stringVal(body.get("aud"));
        if (!googleClientId.trim().equals(aud)) {
            log.warn("Google token audience mismatch");
            throw new MaithilException(MaithilConstants.INVALID_DATA, "Google token audience mismatch");
        }

        String iss = stringVal(body.get("iss"));
        if (!"accounts.google.com".equals(iss) && !"https://accounts.google.com".equals(iss)) {
            throw new MaithilException(MaithilConstants.INVALID_DATA, "Invalid Google token issuer");
        }

        String expStr = stringVal(body.get("exp"));
        try {
            long expEpoch = Long.parseLong(expStr);
            if (Instant.ofEpochSecond(expEpoch).isBefore(Instant.now())) {
                throw new MaithilException(MaithilConstants.INVALID_DATA, "Google sign-in token has expired");
            }
        } catch (NumberFormatException e) {
            throw new MaithilException(MaithilConstants.INVALID_DATA, "Invalid Google token expiry");
        }

        String emailVerified = stringVal(body.get("email_verified"));
        if (!"true".equalsIgnoreCase(emailVerified)) {
            throw new MaithilException(MaithilConstants.INVALID_DATA, "Google account email is not verified");
        }

        String sub = stringVal(body.get("sub"));
        String email = stringVal(body.get("email")).toLowerCase(Locale.ROOT);
        if (sub.isBlank() || email.isBlank()) {
            throw new MaithilException(MaithilConstants.INVALID_DATA, "Google token missing required identity fields");
        }

        String name = stringVal(body.get("name"));
        String picture = stringVal(body.get("picture"));
        return new GoogleTokenClaims(sub, email, name, picture);
    }

    private record GoogleTokenClaims(String sub, String email, String name, String picture) {}

    private static String stringVal(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static String resolveFullName(String name, String email) {
        if (name != null && !name.isBlank()) {
            return name.length() > 100 ? name.substring(0, 100) : name;
        }
        int at = email.indexOf('@');
        String prefix = at > 0 ? email.substring(0, at) : "MaithilArt User";
        return prefix.length() > 100 ? prefix.substring(0, 100) : prefix;
    }

    private static String generateRandomSecret() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
