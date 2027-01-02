package in.maithilart.user.controller;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import in.maithilart.user.dto.UserActivityTrackRequest;
import in.maithilart.user.service.UserActivityService;
import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/user/api/activity")
public class UserActivityController {

    private final UserActivityService activityService;

    public UserActivityController(UserActivityService activityService) {
        this.activityService = activityService;
    }

    @PostMapping("/track")
    public ResponseEntity<Map<String, String>> trackActivity(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Email", required = false) String email,
            @RequestHeader(value = "X-User-Full-Name", required = false) String fullName,
            @RequestHeader(value = "X-Roles", required = false) String roles,
            @RequestBody UserActivityTrackRequest request,
            HttpServletRequest httpRequest) {

        if (userId != null && !userId.isBlank()) {
            String ip = resolveClientIp(httpRequest);
            String ua = httpRequest.getHeader("User-Agent");
            activityService.trackEventAsync(userId, email, fullName, roles, request, ip, ua);
        }
        return ResponseEntity.accepted().body(Map.of("status", "accepted"));
    }

    private String resolveClientIp(HttpServletRequest req) {
        String forwarded = req.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return req.getRemoteAddr();
    }
}
