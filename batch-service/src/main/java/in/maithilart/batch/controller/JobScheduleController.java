package in.maithilart.batch.controller;

import in.maithilart.batch.dto.request.JobScheduleRequest;
import in.maithilart.batch.dto.response.ApiResponse;
import in.maithilart.batch.dto.response.JobScheduleResponse;
import in.maithilart.batch.service.JobScheduleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/batch/api/admin/v1/schedules")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Job Scheduling Engine", description = "APIs for setting dynamic cron schedules, pausing, and resuming triggers on-the-fly")
public class JobScheduleController {

    private final JobScheduleService scheduleService;

    public JobScheduleController(JobScheduleService scheduleService) {
        this.scheduleService = scheduleService;
    }

    @PostMapping("/job/{jobId}")
    @Operation(summary = "Configure or update a dynamic cron schedule for a job")
    public ResponseEntity<ApiResponse<JobScheduleResponse>> setSchedule(
            @PathVariable Long jobId,
            @Valid @RequestBody JobScheduleRequest request) {
        JobScheduleResponse response = scheduleService.updateOrCreateSchedule(jobId, request);
        return ResponseEntity.ok(ApiResponse.ok(response, "Schedule configured successfully"));
    }

    @PostMapping("/{scheduleId}/pause")
    @Operation(summary = "Pause an active cron schedule")
    public ResponseEntity<ApiResponse<Void>> pauseSchedule(@PathVariable Long scheduleId) {
        scheduleService.pauseSchedule(scheduleId);
        return ResponseEntity.ok(ApiResponse.ok(null, "Schedule paused successfully"));
    }

    @PostMapping("/{scheduleId}/resume")
    @Operation(summary = "Resume a paused cron schedule")
    public ResponseEntity<ApiResponse<Void>> resumeSchedule(@PathVariable Long scheduleId) {
        scheduleService.resumeSchedule(scheduleId);
        return ResponseEntity.ok(ApiResponse.ok(null, "Schedule resumed successfully"));
    }

    @PostMapping("/pause-all")
    @Operation(summary = "Switch off (disable) all active job schedules at once without interrupting in-flight runs")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> pauseAllSchedules() {
        int disabledCount = scheduleService.pauseAllSchedules();
        String msg = disabledCount == 0
                ? "All job schedules are already OFF."
                : "Switched off " + disabledCount + " active schedule(s).";
        return ResponseEntity.ok(ApiResponse.ok(Map.of("disabledCount", disabledCount), msg));
    }

    @PostMapping("/resume-all")
    @Operation(summary = "Enable (resume) all currently paused/disabled job schedules at once")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> resumeAllSchedules() {
        int enabledCount = scheduleService.resumeAllSchedules();
        String msg = enabledCount == 0
                ? "All configured job schedules are already ON."
                : "Enabled " + enabledCount + " paused schedule(s).";
        return ResponseEntity.ok(ApiResponse.ok(Map.of("enabledCount", enabledCount), msg));
    }
}
