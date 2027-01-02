package in.maithilart.user.controller;

import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.user.entity.UserActivityEvent;
import in.maithilart.user.service.UserActivityService;

@RestController
@RequestMapping("/user/api/admin/activity")
@PreAuthorize("hasRole('ADMIN')")
public class AdminUserActivityController {

    private final UserActivityService activityService;

    public AdminUserActivityController(UserActivityService activityService) {
        this.activityService = activityService;
    }

    @GetMapping("/live")
    public ResponseEntity<MaithilResponse<Map<String, Object>>> getLiveUsers(
            @RequestParam(defaultValue = "5") int windowMinutes) {
        return ResponseEntity.ok(MaithilResponse.success("LIVE_USERS_FETCHED", "Live users fetched",
                activityService.getLiveUsers(windowMinutes)));
    }

    @GetMapping("/events")
    public ResponseEntity<MaithilResponse<Page<UserActivityEvent>>> getActivityEvents(
            @RequestParam(required = false) String userId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return ResponseEntity.ok(MaithilResponse.success("ACTIVITY_EVENTS_FETCHED", "Activity events fetched",
                activityService.getEvents(userId, page, size)));
    }
}
