package in.maithilart.batch.controller;

import in.maithilart.batch.dto.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@RestController
@RequestMapping("/batch/api/admin/v1/logs")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "System & Logs Console", description = "Admin APIs to inspect, tail, archive, download, and manage microservice logs and server health")
public class AdminLogsController {

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(".log", ".zip", ".gz", ".txt");
    private static final DateTimeFormatter ARCHIVE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
            .withZone(ZoneId.systemDefault());

    @Value("${maithil.logs.dir:}")
    private String configuredLogsDir;

    @Value("${maithil.logging.file-path:}")
    private String loggingFilePath;

    /**
     * Resolves all log directories across the workspace:
     * 1) Explicit MAITHIL_LOGS_DIR / maithil.logs.dir (if set)
     * 2) Shared ../logs (if exists)
     * 3) Every sibling microservice's <service>/logs directory (e.g. ../product-service/logs)
     * 4) Local ./logs directory
     */
    private List<Path> resolveLogRoots() throws IOException {
        LinkedHashSet<Path> roots = new LinkedHashSet<>();

        if (configuredLogsDir != null && !configuredLogsDir.isBlank()) {
            Path p = Paths.get(configuredLogsDir).toAbsolutePath().normalize();
            Files.createDirectories(p);
            roots.add(p);
        }
        if (loggingFilePath != null && !loggingFilePath.isBlank()) {
            Path p = Paths.get(loggingFilePath).toAbsolutePath().normalize();
            if (Files.isDirectory(p)) {
                roots.add(p);
            }
        }
        for (String envKey : List.of("MAITHIL_LOG_DIR", "MAITHIL_LOGS_DIR")) {
            String envDir = System.getenv(envKey);
            if (envDir != null && !envDir.isBlank()) {
                Path p = Paths.get(envDir).toAbsolutePath().normalize();
                if (Files.isDirectory(p)) {
                    roots.add(p);
                }
            }
        }

        Path cwd = Paths.get("").toAbsolutePath().normalize();
        Path workspaceRoot = cwd.getParent() != null ? cwd.getParent() : cwd;

        // Check shared workspace/logs
        Path sharedLogs = workspaceRoot.resolve("logs").normalize();
        if (Files.isDirectory(sharedLogs)) {
            roots.add(sharedLogs);
        }

        // Check every sibling microservice's <service>/logs
        if (Files.isDirectory(workspaceRoot)) {
            try (Stream<Path> dirs = Files.list(workspaceRoot)) {
                dirs.filter(Files::isDirectory).forEach(dir -> {
                    Path svcLogs = dir.resolve("logs").normalize();
                    if (Files.isDirectory(svcLogs)) {
                        roots.add(svcLogs);
                    }
                });
            } catch (IOException ignored) {
            }
        }

        // Fallback: local ./logs
        Path localLogs = cwd.resolve("logs").normalize();
        if (Files.isDirectory(localLogs) || roots.isEmpty()) {
            Files.createDirectories(localLogs);
            roots.add(localLogs);
        }

        return new ArrayList<>(roots);
    }

    private Path resolvePrimaryArchiveDir() throws IOException {
        List<Path> roots = resolveLogRoots();
        return roots.get(0);
    }

    /**
     * Maps a display key like "product-service/product-service.log" or "batch-service.log"
     * back to a real, path-traversal-safe Path inside one of the allowed log roots.
     */
    private Path resolveSafeFile(String fileKey) throws IOException {
        if (fileKey == null || fileKey.isBlank() || fileKey.contains("..") || fileKey.contains("\\")) {
            throw new IllegalArgumentException("Invalid file name");
        }
        String cleaned = fileKey.trim();
        List<Path> roots = resolveLogRoots();

        for (Path root : roots) {
            String servicePrefix = resolveServiceLabel(root);
            // Match "<service>/<filename>"
            if (cleaned.startsWith(servicePrefix + "/")) {
                String leaf = cleaned.substring(servicePrefix.length() + 1);
                if (!leaf.contains("/")) {
                    Path candidate = root.resolve(leaf).normalize();
                    if (candidate.startsWith(root) && Files.exists(candidate)) {
                        return candidate;
                    }
                }
            }
            // Match plain "<filename>" directly inside root
            if (!cleaned.contains("/")) {
                Path candidate = root.resolve(cleaned).normalize();
                if (candidate.startsWith(root) && Files.exists(candidate)) {
                    return candidate;
                }
            }
        }
        throw new IllegalArgumentException("Log file not found: " + fileKey);
    }

    private String resolveServiceLabel(Path logRoot) {
        Path parent = logRoot.getParent();
        if (parent != null && parent.getFileName() != null) {
            String parentName = parent.getFileName().toString();
            if (!parentName.equalsIgnoreCase("maithilart-backend") && !parentName.equalsIgnoreCase("LOCAL")) {
                return parentName;
            }
        }
        return "shared";
    }

    private boolean isAllowedFile(Path p) {
        if (!Files.isRegularFile(p)) return false;
        String lower = p.getFileName().toString().toLowerCase(Locale.ROOT);
        return ALLOWED_EXTENSIONS.stream().anyMatch(lower::endsWith);
    }

    @GetMapping("/files")
    @Operation(summary = "List all log and archive files across all microservices")
    public ResponseEntity<ApiResponse<Map<String, Object>>> listFiles() throws IOException {
        List<Path> roots = resolveLogRoots();
        List<Map<String, Object>> files = new ArrayList<>();
        long totalBytes = 0L;

        for (Path root : roots) {
            String serviceLabel = resolveServiceLabel(root);
            try (Stream<Path> stream = Files.list(root)) {
                for (Path p : stream.filter(this::isAllowedFile).toList()) {
                    long size = Files.size(p);
                    totalBytes += size;
                    String leafName = p.getFileName().toString();
                    String lower = leafName.toLowerCase(Locale.ROOT);
                    String type = (lower.endsWith(".zip") || lower.endsWith(".gz")) ? "ARCHIVE" : "LOG";
                    String key = serviceLabel + "/" + leafName;

                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("name", key);
                    item.put("sizeBytes", size);
                    item.put("lastModified", Files.getLastModifiedTime(p).toInstant().toString());
                    item.put("type", type);
                    item.put("service", "ARCHIVE".equals(type) ? "archives" : inferServiceName(serviceLabel, leafName));
                    files.add(item);
                }
            } catch (IOException ignored) {
            }
        }

        files.sort((a, b) -> String.valueOf(b.get("lastModified")).compareTo(String.valueOf(a.get("lastModified"))));

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("logsDir", roots.stream().map(Path::toString).toList());
        payload.put("totalBytes", totalBytes);
        payload.put("files", files);
        return ResponseEntity.ok(ApiResponse.ok(payload, "Log files listed"));
    }

    private String inferServiceName(String folderLabel, String fileName) {
        String combined = (folderLabel + " " + fileName).toLowerCase(Locale.ROOT);
        if (combined.contains("gateway")) return "api-gateway";
        if (combined.contains("auth")) return "auth-service";
        if (combined.contains("product")) return "product-service";
        if (combined.contains("inventory")) return "inventory-service";
        if (combined.contains("cart")) return "cart-service";
        if (combined.contains("order")) return "order-service";
        if (combined.contains("payment")) return "payment-service";
        if (combined.contains("user")) return "user-service";
        if (combined.contains("notification")) return "notification-service";
        if (combined.contains("batch")) return "batch-service";
        if (combined.contains("event")) return "eventbus";
        return folderLabel;
    }

    @GetMapping("/tail")
    @Operation(summary = "Read paginated or full log file with optional level and search filters")
    public ResponseEntity<ApiResponse<Map<String, Object>>> tailLog(
            @RequestParam String file,
            @RequestParam(defaultValue = "200") int lines,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "false") boolean full,
            @RequestParam(defaultValue = "ALL") String level,
            @RequestParam(required = false) String search) throws IOException {

        Path target = resolveSafeFile(file);
        int pageSize = Math.min(Math.max(lines, 25), 2000);
        long fileSize = Files.size(target);
        long maxReadBytes = full ? (4L * 1024L * 1024L) : (512L * 1024L);
        long startPos = Math.max(0L, fileSize - maxReadBytes);
        boolean truncatedBySize = startPos > 0;

        byte[] buffer;
        try (RandomAccessFile raf = new RandomAccessFile(target.toFile(), "r")) {
            raf.seek(startPos);
            int toRead = (int) (fileSize - startPos);
            buffer = new byte[toRead];
            raf.readFully(buffer);
        }

        String content = new String(buffer, StandardCharsets.UTF_8);
        String[] allLines = content.isEmpty() ? new String[0] : content.split("\\r?\\n");
        String normLevel = level != null ? level.trim().toUpperCase(Locale.ROOT) : "ALL";
        String normSearch = search != null ? search.trim().toLowerCase(Locale.ROOT) : "";

        List<String> filtered = new ArrayList<>();
        for (String line : allLines) {
            if (!"ALL".equals(normLevel) && !line.toUpperCase(Locale.ROOT).contains(normLevel)) {
                continue;
            }
            if (!normSearch.isEmpty() && !line.toLowerCase(Locale.ROOT).contains(normSearch)) {
                continue;
            }
            filtered.add(line);
        }

        int totalMatched = filtered.size();
        int totalPages = Math.max(1, (int) Math.ceil((double) totalMatched / pageSize));
        int safePage = Math.min(Math.max(page, 1), totalPages);
        int toIndex = Math.max(0, totalMatched - (safePage - 1) * pageSize);
        int fromIndex = Math.max(0, toIndex - pageSize);
        List<String> pageLines = filtered.subList(fromIndex, toIndex);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("file", file);
        payload.put("sizeBytes", fileSize);
        payload.put("matchedLines", totalMatched);
        payload.put("returnedLines", pageLines.size());
        payload.put("page", safePage);
        payload.put("pageSize", pageSize);
        payload.put("totalPages", totalPages);
        payload.put("startLineNumber", fromIndex + 1);
        payload.put("full", full);
        payload.put("truncatedBySize", truncatedBySize);
        payload.put("lines", pageLines);
        return ResponseEntity.ok(ApiResponse.ok(payload, "Log lines fetched"));
    }

    @GetMapping("/download")
    @Operation(summary = "Download a log or zip archive file")
    public ResponseEntity<Resource> downloadFile(@RequestParam String file) throws IOException {
        Path target = resolveSafeFile(file);
        Resource resource = new FileSystemResource(target);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + target.getFileName() + "\"")
                .contentLength(Files.size(target))
                .body(resource);
    }

    @PostMapping("/archive")
    @Operation(summary = "Create a ZIP archive of all microservice .log files")
    public ResponseEntity<ApiResponse<Map<String, Object>>> archiveLogs(
            @RequestBody(required = false) Map<String, Object> body) throws IOException {

        List<Path> roots = resolveLogRoots();
        Map<String, Path> toZip = new LinkedHashMap<>();

        Object requested = body != null ? body.get("files") : null;
        if (requested instanceof List<?> list && !list.isEmpty()) {
            for (Object item : list) {
                String key = String.valueOf(item);
                Path p = resolveSafeFile(key);
                toZip.put(key, p);
            }
        } else {
            for (Path root : roots) {
                String svc = resolveServiceLabel(root);
                try (Stream<Path> stream = Files.list(root)) {
                    stream.filter(p -> Files.isRegularFile(p) && p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".log"))
                            .forEach(p -> toZip.put(svc + "/" + p.getFileName().toString(), p));
                } catch (IOException ignored) {
                }
            }
        }

        if (toZip.isEmpty()) {
            throw new IllegalArgumentException("No log files available to archive");
        }

        Path archiveDir = resolvePrimaryArchiveDir();
        String archiveName = "logs-archive-" + ARCHIVE_FMT.format(Instant.now()) + ".zip";
        Path zipPath = archiveDir.resolve(archiveName);

        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zipPath))) {
            for (Map.Entry<String, Path> entry : toZip.entrySet()) {
                zos.putNextEntry(new ZipEntry(entry.getKey()));
                Files.copy(entry.getValue(), zos);
                zos.closeEntry();
            }
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", resolveServiceLabel(archiveDir) + "/" + archiveName);
        payload.put("sizeBytes", Files.size(zipPath));
        payload.put("filesIncluded", toZip.size());
        return ResponseEntity.ok(ApiResponse.ok(payload, "Archive created: " + archiveName));
    }

    @PostMapping("/clear")
    @Operation(summary = "Truncate a log file to exact 0 bytes in-place without deleting it")
    public ResponseEntity<ApiResponse<Map<String, Object>>> clearLogFile(@RequestParam String file) throws IOException {
        Path target = resolveSafeFile(file);
        try (java.nio.channels.FileChannel ch = java.nio.channels.FileChannel.open(target, StandardOpenOption.WRITE)) {
            ch.truncate(0);
        }
        Map<String, Object> payload = Map.of(
                "file", file,
                "sizeBytes", Files.size(target),
                "cleared", true
        );
        return ResponseEntity.ok(ApiResponse.ok(payload, "Log file cleared to 0 bytes"));
    }

    @DeleteMapping("/files")
    @Operation(summary = "Delete a log/archive file, or truncate if actively locked")
    public ResponseEntity<ApiResponse<Map<String, Object>>> deleteOrTruncateFile(@RequestParam String file) throws IOException {
        Path target = resolveSafeFile(file);

        boolean deleted = false;
        boolean truncated = false;
        try {
            Files.delete(target);
            deleted = true;
        } catch (IOException lockedEx) {
            Files.write(target, new byte[0], StandardOpenOption.TRUNCATE_EXISTING);
            truncated = true;
        }

        Map<String, Object> payload = Map.of(
                "file", file,
                "deleted", deleted,
                "truncated", truncated
        );
        return ResponseEntity.ok(ApiResponse.ok(payload, deleted ? "File deleted" : "Active log file cleared (truncated)"));
    }

    @GetMapping("/system-health")
    @Operation(summary = "Get live JVM, CPU, disk, and logs storage health")
    public ResponseEntity<ApiResponse<Map<String, Object>>> systemHealth() throws IOException {
        List<Path> roots = resolveLogRoots();
        Runtime rt = Runtime.getRuntime();
        long heapUsedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
        long heapMaxMb = rt.maxMemory() / (1024 * 1024);
        long uptimeSeconds = ManagementFactory.getRuntimeMXBean().getUptime() / 1000;

        FileStore store = Files.getFileStore(roots.get(0));
        long diskFreeGb = store.getUsableSpace() / (1024L * 1024L * 1024L);
        long diskTotalGb = store.getTotalSpace() / (1024L * 1024L * 1024L);

        long logsBytes = 0L;
        int fileCount = 0;
        for (Path root : roots) {
            try (Stream<Path> stream = Files.list(root)) {
                for (Path p : stream.filter(this::isAllowedFile).toList()) {
                    logsBytes += Files.size(p);
                    fileCount++;
                }
            } catch (IOException ignored) {
            }
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("heapUsedMb", heapUsedMb);
        payload.put("heapMaxMb", heapMaxMb);
        payload.put("cpuCores", rt.availableProcessors());
        payload.put("uptimeSeconds", uptimeSeconds);
        payload.put("osName", System.getProperty("os.name"));
        payload.put("diskFreeGb", diskFreeGb);
        payload.put("diskTotalGb", diskTotalGb);
        payload.put("logsDir", roots.get(0).toString());
        payload.put("logsTotalBytes", logsBytes);
        payload.put("fileCount", fileCount);
        return ResponseEntity.ok(ApiResponse.ok(payload, "System health fetched"));
    }
}
