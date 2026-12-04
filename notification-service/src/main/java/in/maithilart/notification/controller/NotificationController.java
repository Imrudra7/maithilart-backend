package in.maithilart.notification.controller;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.common.exception.MaithilException;
import in.maithilart.common.security.MaithilPrincipal;
import in.maithilart.notification.dto.NewsletterSubscribeRequest;
import in.maithilart.notification.dto.NotificationAdminResponse;
import in.maithilart.notification.dto.NotificationPreferenceResponse;
import in.maithilart.notification.dto.NotificationPreferenceUpdateRequest;
import in.maithilart.notification.service.NotificationSubscriptionService;
import in.maithilart.notification.util.NotifCurrentUserProvider;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/notification/api")
public class NotificationController {

    private final NotificationSubscriptionService subscriptionService;
    private final NotifCurrentUserProvider currentUserProvider;

    public NotificationController(
            NotificationSubscriptionService subscriptionService,
            NotifCurrentUserProvider currentUserProvider) {
        this.subscriptionService = subscriptionService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/preferences")
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public ResponseEntity<MaithilResponse<NotificationPreferenceResponse>> getMyPreferences() {
        MaithilPrincipal principal = requirePrincipal();
        NotificationPreferenceResponse res = subscriptionService.getOrCreateForUser(
                UUID.fromString(principal.getUserId()), principal.getEmail());
        return ResponseEntity.ok(MaithilResponse.success(
                "NOTIFICATION_PREFERENCES_FETCHED",
                "Notification preferences fetched successfully",
                res));
    }

    @PutMapping("/preferences")
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public ResponseEntity<MaithilResponse<NotificationPreferenceResponse>> updateMyPreferences(
            @RequestBody NotificationPreferenceUpdateRequest request) {
        MaithilPrincipal principal = requirePrincipal();
        NotificationPreferenceResponse res = subscriptionService.updateForUser(
                UUID.fromString(principal.getUserId()), principal.getEmail(), request);
        return ResponseEntity.ok(MaithilResponse.success(
                "NOTIFICATION_PREFERENCES_UPDATED",
                "Notification preferences updated successfully",
                res));
    }

    @GetMapping("/my")
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public ResponseEntity<MaithilResponse<Page<NotificationAdminResponse>>> getMyNotifications(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        MaithilPrincipal principal = requirePrincipal();
        Page<NotificationAdminResponse> res = subscriptionService.getMyNotifications(
                UUID.fromString(principal.getUserId()), principal.getEmail(), page, size);
        return ResponseEntity.ok(MaithilResponse.success(
                "USER_NOTIFICATIONS_FETCHED",
                "Notifications fetched successfully",
                res));
    }

    @PostMapping("/public/newsletter/subscribe")
    public ResponseEntity<MaithilResponse<NotificationPreferenceResponse>> subscribeNewsletter(
            @Valid @RequestBody NewsletterSubscribeRequest request) {
        NotificationPreferenceResponse res = subscriptionService.subscribeNewsletter(request);
        return ResponseEntity.ok(MaithilResponse.success(
                "NEWSLETTER_SUBSCRIBED",
                "Subscribed to MaithilHaat updates successfully",
                res));
    }

    @GetMapping("/public/unsubscribe")
    public ResponseEntity<MaithilResponse<NotificationPreferenceResponse>> unsubscribeGet(
            @RequestParam String token,
            @RequestParam(required = false) String channel,
            @RequestParam(required = false) String topic) {
        NotificationPreferenceResponse res = subscriptionService.unsubscribeByToken(token, channel, topic);
        return ResponseEntity.ok(MaithilResponse.success(
                "NOTIFICATION_UNSUBSCRIBED",
                "Notification subscription updated successfully",
                res));
    }

    @PostMapping("/public/unsubscribe")
    public ResponseEntity<MaithilResponse<NotificationPreferenceResponse>> unsubscribePost(
            @RequestParam String token,
            @RequestParam(required = false) String channel,
            @RequestParam(required = false) String topic) {
        return unsubscribeGet(token, channel, topic);
    }

    private MaithilPrincipal requirePrincipal() {
        MaithilPrincipal principal = currentUserProvider.getCurrentUser();
        if (principal == null || principal.getUserId() == null) {
            throw new MaithilException(MaithilConstants.UNAUTHORIZED, "User authentication is required");
        }
        return principal;
    }
}
