package in.maithilart.batch.controller;

import in.maithilart.batch.dto.response.ApiResponse;
import in.maithilart.common.concurrency.DynamicThreadSizing;
import in.maithilart.common.concurrency.DynamicThreadSizing.PoolWorkloadType;
import in.maithilart.common.concurrency.MaithilExecutorRegistry;
import in.maithilart.common.concurrency.MaithilExecutorRegistry.PoolSnapshot;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/batch/api/admin/v1/threads")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Concurrency & Dynamic Thread Pools", description = "Inspect active thread pool metrics and dynamically compute or resize worker thread counts")
public class ThreadPoolController {

    private final MaithilExecutorRegistry registry;

    public ThreadPoolController(MaithilExecutorRegistry registry) {
        this.registry = registry;
    }

    @GetMapping
    @Operation(summary = "List live thread pool snapshots and dynamically recommended thread counts")
    public ApiResponse<Map<String, Object>> getThreadPools() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("availableCpuCores", DynamicThreadSizing.availableCores());
        payload.put("recommendedThreads", registry.getRecommendedThreadSummary());
        payload.put("pools", registry.getAllPoolSnapshots());
        return ApiResponse.ok(payload);
    }

    @GetMapping("/optimal")
    @Operation(summary = "Get the dynamically calculated optimal thread count for a workload type")
    public ApiResponse<Map<String, Object>> getOptimalThreads(@RequestParam(defaultValue = "EXTERNAL_HTTP") String workload) {
        PoolWorkloadType type = PoolWorkloadType.valueOf(workload.trim().toUpperCase(Locale.ROOT));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("workload", type.name());
        result.put("optimalThreads", registry.getOptimalThreadCount(type));
        result.put("availableCpuCores", DynamicThreadSizing.availableCores());
        return ApiResponse.ok(result);
    }

    @PostMapping("/{poolName}/resize")
    @Operation(summary = "Dynamically resize a managed worker pool within CPU & DB safety bounds")
    public ApiResponse<PoolSnapshot> resizePool(
            @PathVariable String poolName,
            @RequestParam int core,
            @RequestParam int max) {
        PoolSnapshot updated = registry.resizePool(poolName, core, max);
        return ApiResponse.ok(updated, "Thread pool resized dynamically");
    }
}
