package in.maithilart.batch.controller;

import in.maithilart.batch.dto.response.ApiResponse;
import in.maithilart.batch.dto.response.MicroserviceBeansResponse;
import in.maithilart.batch.dto.response.MicroserviceInfoResponse;
import in.maithilart.batch.service.MicroserviceDiscoveryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/batch/api/admin/v1/microservices")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Microservice Batch Discovery", description = "Discover configured microservices and their MaithilBatchJob beans")
public class MicroserviceDiscoveryController {

    private final MicroserviceDiscoveryService discoveryService;

    public MicroserviceDiscoveryController(MicroserviceDiscoveryService discoveryService) {
        this.discoveryService = discoveryService;
    }

    @GetMapping
    @Operation(summary = "List all registered microservices and their internal batch configuration")
    public ResponseEntity<ApiResponse<List<MicroserviceInfoResponse>>> listMicroservices() {
        return ResponseEntity.ok(ApiResponse.ok(discoveryService.listMicroservices()));
    }

    @GetMapping("/beans/all")
    @Operation(summary = "Discover MaithilBatchJob beans across all registered microservices concurrently")
    public ResponseEntity<ApiResponse<List<MicroserviceBeansResponse>>> discoverAllBeans() {
        return ResponseEntity.ok(ApiResponse.ok(discoveryService.discoverAllBeans()));
    }

    @GetMapping("/{serviceId}/beans")
    @Operation(summary = "Discover all MaithilBatchJob Spring beans exposed by a microservice")
    public ResponseEntity<ApiResponse<MicroserviceBeansResponse>> discoverBeans(@PathVariable String serviceId) {
        MicroserviceBeansResponse response = discoveryService.discoverBeans(serviceId);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }
}
