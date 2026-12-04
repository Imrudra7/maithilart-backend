package in.maithilart.common.logging;

import in.maithilart.common.aspect.LoggingAspect;
import in.maithilart.common.constants.MaithilConstants;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Standardized HTTP entry/exit tracer for all Servlet microservices.
 * Works seamlessly alongside service-level TraceFilter (Ordered.HIGHEST_PRECEDENCE)
 * and ensures every request has a correlation ID, response trace header, user MDC,
 * and structured API IN / API OUT timing logs.
 */
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class StandardHttpTraceFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(StandardHttpTraceFilter.class);
    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();

    private final MaithilLoggingProperties properties;

    public StandardHttpTraceFilter(MaithilLoggingProperties properties) {
        this.properties = properties;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!properties.isEnabled() || !properties.isTraceRequests()) {
            return true;
        }
        String uri = request.getRequestURI();
        for (String pattern : properties.getExcludePaths()) {
            if (pattern != null && PATH_MATCHER.match(pattern, uri)) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        boolean generatedTrace = false;
        String pulse = MDC.get(MaithilConstants.MDC_KEY);
        if (pulse == null || pulse.isBlank() || "N/A".equalsIgnoreCase(pulse)) {
            String headerTrace = request.getHeader(MaithilConstants.CORRELATION_ID_HEADER);
            if (headerTrace != null && !headerTrace.isBlank()) {
                pulse = headerTrace.trim();
            } else {
                pulse = "tr-" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
            }
            MDC.put(MaithilConstants.MDC_KEY, pulse);
            generatedTrace = true;
        }

        String caller = MDC.get("caller");
        boolean setCaller = false;
        if (caller == null || caller.isBlank()) {
            String headerCaller = request.getHeader(MaithilConstants.CALLER_SERVICE_HEADER);
            caller = (headerCaller != null && !headerCaller.isBlank()) ? headerCaller.trim() : "direct";
            MDC.put("caller", caller);
            setCaller = true;
        }

        String method = request.getMethod();
        String uri = request.getRequestURI();
        if (MDC.get("method") == null) MDC.put("method", method);
        if (MDC.get("uri") == null) MDC.put("uri", uri);

        String userId = resolveUser(request);
        MDC.put("userId", userId);
        MDC.put("callDepth", "0");

        // Echo trace header on response so clients/gateway can correlate immediately
        response.setHeader(MaithilConstants.CORRELATION_ID_HEADER, pulse);

        String query = request.getQueryString();
        String queryPart = (query != null && !query.isBlank()) ? ("?" + query) : "";
        String ip = resolveClientIp(request);

        long startMs = System.currentTimeMillis();
        LoggingAspect.resetThreadCallStack();

        log.info("==> API IN  {} {}{} | caller={} | user={} | ip={}",
                method, uri, queryPart, caller, userId, ip);

        try {
            filterChain.doFilter(request, response);
        } finally {
            long durationMs = System.currentTimeMillis() - startMs;
            int status = response.getStatus();
            boolean slow = durationMs >= properties.getSlowThresholdMs();
            String slowTag = slow ? " [SLOW]" : "";

            if (status >= 500) {
                log.error("<== API OUT {} {} | status={} | time={} ms{}", method, uri, status, durationMs, slowTag);
            } else if (status >= 400 || slow) {
                log.warn("<== API OUT {} {} | status={} | time={} ms{}", method, uri, status, durationMs, slowTag);
            } else {
                log.info("<== API OUT {} {} | status={} | time={} ms", method, uri, status, durationMs);
            }

            LoggingAspect.resetThreadCallStack();
            MDC.remove("userId");
            MDC.remove("callDepth");
            if (generatedTrace) {
                MDC.remove(MaithilConstants.MDC_KEY);
            }
            if (setCaller) {
                MDC.remove("caller");
            }
        }
    }

    private String resolveUser(HttpServletRequest request) {
        String userHeader = request.getHeader("X-User-Id");
        if (userHeader != null && !userHeader.isBlank()) {
            return userHeader.trim();
        }
        String emailHeader = request.getHeader("X-User-Email");
        if (emailHeader != null && !emailHeader.isBlank()) {
            return emailHeader.trim();
        }
        return "anonymous";
    }

    private String resolveClientIp(HttpServletRequest request) {
        String fwd = request.getHeader("X-Forwarded-For");
        if (fwd != null && !fwd.isBlank()) {
            int comma = fwd.indexOf(',');
            return (comma > 0 ? fwd.substring(0, comma) : fwd).trim();
        }
        return request.getRemoteAddr();
    }
}
