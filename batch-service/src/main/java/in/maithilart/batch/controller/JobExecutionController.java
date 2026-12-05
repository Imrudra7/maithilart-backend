package in.maithilart.batch.controller;

import in.maithilart.batch.constant.ExecutionStatus;
import in.maithilart.batch.constant.TriggerType;
import in.maithilart.batch.dto.request.JobTriggerRequest;
import in.maithilart.batch.dto.response.ApiResponse;
import in.maithilart.batch.dto.response.JobExecutionResponse;
import in.maithilart.batch.entity.JobExecutionRecord;
import in.maithilart.batch.service.JobExecutionService;
import in.maithilart.common.security.MaithilPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/batch/api/admin/v1/executions")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Job Execution & Monitoring", description = "APIs for triggering runs, tracking real-time status, step metrics, and viewing history")
public class JobExecutionController {

    private final JobExecutionService executionService;

    public JobExecutionController(JobExecutionService executionService) {
        this.executionService = executionService;
    }

    @PostMapping("/trigger/{jobId}")
    @Operation(summary = "Run a batch job immediately (or asynchronously when async=true) with optional parameter overrides")
    public ResponseEntity<ApiResponse<JobExecutionResponse>> triggerJob(
            @PathVariable Long jobId,
            @RequestParam(defaultValue = "false") boolean async,
            @RequestBody(required = false) JobTriggerRequest request,
            Authentication authentication) {

        String actorFallback = "HAATMANAGER_ADMIN";
        if (authentication != null && authentication.getPrincipal() instanceof MaithilPrincipal principal
                && principal.getEmail() != null && !principal.getEmail().isBlank()) {
            actorFallback = principal.getEmail();
        }
        String triggeredBy = (request != null && request.getTriggeredBy() != null && !request.getTriggeredBy().isBlank())
                ? request.getTriggeredBy()
                : actorFallback;
        var params = (request != null) ? request.getParameters() : null;

        if (async) {
            JobExecutionRecord record = executionService.triggerJobAsync(jobId, params, TriggerType.MANUAL, triggeredBy);
            return ResponseEntity.status(HttpStatus.ACCEPTED)
                    .body(ApiResponse.ok(executionService.mapToResponse(record), "Job execution started in background"));
        }

        JobExecutionRecord record = executionService.executeJob(jobId, params, TriggerType.MANUAL, triggeredBy);
        return ResponseEntity.ok(ApiResponse.ok(executionService.mapToResponse(record), "Job execution completed"));
    }

    @GetMapping
    @Operation(summary = "Get execution history with optional filters, sorting, and pagination")
    public ResponseEntity<ApiResponse<Page<JobExecutionResponse>>> getExecutionHistory(
            @RequestParam(required = false) Long jobId,
            @RequestParam(required = false) ExecutionStatus status,
            @RequestParam(required = false) TriggerType triggerType,
            @RequestParam(required = false) String search,
            @RequestParam(required = false, defaultValue = "startTime") String sortBy,
            @RequestParam(required = false, defaultValue = "desc") String sortDir,
            @ParameterObject @PageableDefault(size = 10) Pageable pageable) {
        Page<JobExecutionResponse> history = executionService.getExecutionHistory(
                jobId, status, triggerType, search, sortBy, sortDir, pageable);
        return ResponseEntity.ok(ApiResponse.ok(history));
    }

    @GetMapping("/{executionId}")
    @Operation(summary = "Get detailed execution breakdown and step counts for a specific run")
    public ResponseEntity<ApiResponse<JobExecutionResponse>> getExecutionDetail(@PathVariable String executionId) {
        JobExecutionResponse detail = executionService.getExecutionDetail(executionId);
        return ResponseEntity.ok(ApiResponse.ok(detail));
    }
}
