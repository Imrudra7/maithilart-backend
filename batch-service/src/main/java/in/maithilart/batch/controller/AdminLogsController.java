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

    private Path resolveLogsRoot() throws IOException {
        if (configuredLogsDir != null && !configuredLogsDir.isBlank()) {
            Path p = Paths.get(configuredLogsDir).toAbsolutePath().normalize();
            Files.createDirectories(p);
            return p;
        }
        String envDir = System.getenv("MAITHIL_LOGS_DIR");
        if (envDir != null && !envDir.isBlank()) {
            Path p = Paths.get(envDir).toAbsolutePath().normalize();
            Files.createDirectories(p);
            return p;
        }
        Path parentLogs = Paths.get("..", "logs").toAbsolutePath().normalize();
        if (Files.isDirectory(parentLogs)) {
            return parentLogs;
        }
        Path localLogs = Paths.get("logs").toAbsolutePath().normalize();
        Files.createDirectories(localLogs);
        return localLogs;
    }

    private Path resolveSafeFile(String fileName) throws IOException {
        if (fileName == null || fileName.isBlank()
                || fileName.contains("..") || fileName.contains("/") || fileName.contains("\\")) {
            throw new IllegalArgumentException("Invalid file name");
        }
        Path root = resolveLogsRoot();
        Path resolved = root.resolve(fileName).normalize();
        if (!resolved.startsWith(root)) {
            throw new IllegalArgumentException("Path traversal blocked");
        }
        return resolved;
    }

    private boolean isAllowedFile(Path p) {
        if (!Files.isRegularFile(p)) return false;
        String lower = p.getFileName().toString().toLowerCase(Locale.ROOT);
        return ALLOWED_EXTENSIONS.stream().anyMatch(lower::endsWith);
    }

    @GetMapping("/files")
    @Operation(summary = "List all log and archive files in the logs directory")
    public ResponseEntity<ApiResponse<Map<String, Object>>> listFiles() throws IOException {
        Path root = resolveLogsRoot();
        List<Map<String, Object>> files = new ArrayList<>();
        long totalBytes = 0L;

        try (Stream<Path> stream = Files.list(root)) {
            List<Path> sorted = stream
                    .filter(this::isAllowedFile)
                    .sorted((a, b) -> {
                        try {
                            return Files.getLastModifiedTime(b).compareTo(Files.getLastModifiedTime(a));
                        } catch (IOException e) {
                            return 0;
                        }
                    })
                    .toList();

            for (Path p : sorted) {
                long size = Files.size(p);
                totalBytes += size;
                String name = p.getFileName().toString();
                String lower = name.toLowerCase(Locale.ROOT);
                String type = (lower.endsWith(".zip") || lower.endsWith(".gz")) ? "ARCHIVE" : "LOG";

                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", name);
                item.put("sizeBytes", size);
                item.put("lastModified", Files.getLastModifiedTime(p).toInstant().toString());
                item.put("type", type);
                item.put("service", inferServiceName(name, type));
                files.add(item);
            }
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("logsDir", root.toString());
        payload.put("totalBytes", totalBytes);
        payload.put("files", files);
        return ResponseEntity.ok(ApiResponse.ok(payload, "Log files listed"));
    }

    private String inferServiceName(String fileName, String type) {
        if ("ARCHIVE".equals(type)) return "archives";
        String lower = fileName.toLowerCase(Locale.ROOT)
                .replaceAll("\\.(log|txt|gz|zip)$", "")
                .replaceAll("-\\d{4}-\\d{2}-\\d{2}.*$", "");
        if (lower.contains("gateway")) return "api-gateway";
        if (lower.contains("auth")) return "auth-service";
        if (lower.contains("product")) return "product-service";
        if (lower.contains("inventory")) return "inventory-service";
        if (lower.contains("cart")) return "cart-service";
        if (lower.contains("order")) return "order-service";
        if (lower.contains("payment")) return "payment-service";
        if (lower.contains("user")) return "user-service";
        if (lower.contains("notification")) return "notification-service";
        if (lower.contains("batch")) return "batch-service";
        if (lower.contains("event")) return "eventbus";
        return lower.isBlank() ? "other" : lower;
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
        if (!Files.exists(target) || !Files.isRegularFile(target)) {
            throw new IllegalArgumentException("Log file not found: " + file);
        }

        int pageSize = Math.min(Math.max(lines, 25), 2000);
        long fileSize = Files.size(target);
        // Tail mode reads up to last 512 KB; Full mode reads up to 4 MB safely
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
        // Page 1 = latest lines (end of file) so admins see newest logs first, or paginate backward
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
        if (!Files.exists(target) || !Files.isRegularFile(target)) {
            return ResponseEntity.notFound().build();
        }
        Resource resource = new FileSystemResource(target);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + target.getFileName() + "\"")
                .contentLength(Files.size(target))
                .body(resource);
    }

    @PostMapping("/archive")
    @Operation(summary = "Create a ZIP archive of selected or all .log files")
    public ResponseEntity<ApiResponse<Map<String, Object>>> archiveLogs(
            @RequestBody(required = false) Map<String, Object> body) throws IOException {

        Path root = resolveLogsRoot();
        List<Path> toZip = new ArrayList<>();

        Object requested = body != null ? body.get("files") : null;
        if (requested instanceof List<?> list && !list.isEmpty()) {
            for (Object item : list) {
                Path p = resolveSafeFile(String.valueOf(item));
                if (Files.isRegularFile(p)) {
                    toZip.add(p);
                }
            }
        } else {
            try (Stream<Path> stream = Files.list(root)) {
                stream.filter(p -> Files.isRegularFile(p) && p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".log"))
                        .forEach(toZip::add);
            }
        }

        if (toZip.isEmpty()) {
            throw new IllegalArgumentException("No log files available to archive");
        }

        String archiveName = "logs-archive-" + ARCHIVE_FMT.format(Instant.now()) + ".zip";
        Path zipPath = root.resolve(archiveName);

        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zipPath))) {
            for (Path src : toZip) {
                zos.putNextEntry(new ZipEntry(src.getFileName().toString()));
                Files.copy(src, zos);
                zos.closeEntry();
            }
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", archiveName);
        payload.put("sizeBytes", Files.size(zipPath));
        payload.put("filesIncluded", toZip.size());
        return ResponseEntity.ok(ApiResponse.ok(payload, "Archive created: " + archiveName));
    }

    @DeleteMapping("/files")
    @Operation(summary = "Delete a log/archive file, or truncate if actively locked")
    public ResponseEntity<ApiResponse<Map<String, Object>>> deleteOrTruncateFile(@RequestParam String file) throws IOException {
        Path target = resolveSafeFile(file);
        if (!Files.exists(target)) {
            throw new IllegalArgumentException("File not found: " + file);
        }

        boolean deleted = false;
        boolean truncated = false;
        try {
            Files.delete(target);
            deleted = true;
        } catch (IOException lockedEx) {
            // Active log file on Windows may be locked; truncate in-place instead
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
        Path root = resolveLogsRoot();
        Runtime rt = Runtime.getRuntime();
        long heapUsedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
        long heapMaxMb = rt.maxMemory() / (1024 * 1024);
        long uptimeSeconds = ManagementFactory.getRuntimeMXBean().getUptime() / 1000;

        FileStore store = Files.getFileStore(root);
        long diskFreeGb = store.getUsableSpace() / (1024L * 1024L * 1024L);
        long diskTotalGb = store.getTotalSpace() / (1024L * 1024L * 1024L);

        long logsBytes = 0L;
        int fileCount = 0;
        try (Stream<Path> stream = Files.list(root)) {
            for (Path p : stream.filter(this::isAllowedFile).toList()) {
                logsBytes += Files.size(p);
                fileCount++;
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
        payload.put("logsDir", root.toString());
        payload.put("logsTotalBytes", logsBytes);
        payload.put("fileCount", fileCount);
        return ResponseEntity.ok(ApiResponse.ok(payload, "System health fetched"));
    }
}
