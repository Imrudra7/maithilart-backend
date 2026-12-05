package in.maithilart.batch.security;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import in.maithilart.common.security.MaithilPrincipal;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
public class GatewayVerificationFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(GatewayVerificationFilter.class);

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/actuator") || path.startsWith("/batch/api/internal/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        String gatewayAuth = request.getHeader("X-Gateway-Auth");
        if (!"verified".equals(gatewayAuth)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("application/json");
            response.getWriter().write("{\"success\":false,\"message\":\"Gateway verification required\"}");
            return;
        }

        String userId = request.getHeader("X-User-Id");
        String rolesHeader = request.getHeader("X-Roles");
        String userEmail = request.getHeader("X-User-Email");
        String fullName = request.getHeader("X-User-Full-Name");
        MaithilPrincipal principal = new MaithilPrincipal(userId, userEmail, fullName);

        log.debug("Batch gateway auth path={} method={} userId={} roles={}",
                request.getRequestURI(), request.getMethod(), userId, rolesHeader);

        if (userId != null && rolesHeader != null) {
            String[] roles = rolesHeader.split(",");
            List<SimpleGrantedAuthority> authorities = new ArrayList<>();

            for (String role : roles) {
                String trimmed = role.trim().toUpperCase();
                if (!trimmed.isEmpty()) {
                    String formattedRole = trimmed.startsWith("ROLE_") ? trimmed : "ROLE_" + trimmed;
                    authorities.add(new SimpleGrantedAuthority(formattedRole));
                }
            }

            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(principal, userEmail, authorities);
            SecurityContextHolder.getContext().setAuthentication(authentication);
        } else {
            log.warn("Batch gateway auth missing identity headers path={} userIdPresent={} rolesPresent={}",
                    request.getRequestURI(), userId != null, rolesHeader != null);
        }

        filterChain.doFilter(request, response);
    }
}
