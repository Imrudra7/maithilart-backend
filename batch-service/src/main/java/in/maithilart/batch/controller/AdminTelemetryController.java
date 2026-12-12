package in.maithilart.batch.controller;

import in.maithilart.batch.dto.response.ApiResponse;
import in.maithilart.batch.service.TelemetryCollectorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/batch/api/admin/v1/telemetry")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Live Observability & Telemetry", description = "Grafana-style real-time JVM, HTTP, CPU, and DB pool telemetry across all microservices")
public class AdminTelemetryController {

    private final TelemetryCollectorService telemetryService;

    public AdminTelemetryController(TelemetryCollectorService telemetryService) {
        this.telemetryService = telemetryService;
    }

    @GetMapping("/overview")
    @Operation(summary = "Get fleet-wide live telemetry summary, service status matrix, and time-series")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getOverview(
            @RequestParam(defaultValue = "15") int windowMinutes) {
        return ResponseEntity.ok(ApiResponse.ok(telemetryService.getOverview(windowMinutes), "Fleet telemetry fetched"));
    }

    @GetMapping("/service/{serviceName}")
    @Operation(summary = "Get live time-series telemetry for a specific microservice")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getServiceTelemetry(
            @PathVariable String serviceName,
            @RequestParam(defaultValue = "15") int windowMinutes) {
        return ResponseEntity.ok(ApiResponse.ok(
                telemetryService.getServiceTelemetry(serviceName, windowMinutes),
                "Service telemetry fetched"));
    }

    @PostMapping("/poll")
    @Operation(summary = "Trigger an immediate telemetry snapshot across all microservices")
    public ResponseEntity<ApiResponse<Map<String, Object>>> pollNow() {
        telemetryService.collectSnapshot();
        return ResponseEntity.ok(ApiResponse.ok(telemetryService.getOverview(15), "Telemetry refreshed"));
    }
}
