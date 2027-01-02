package in.maithilart.gateway.security;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Mono;

@Component
public class GlobalGatewaySecurityFilter implements GlobalFilter, Ordered {
    private static final List<String> CLIENT_FORBIDDEN_HEADERS = List.of("X-Gateway-Auth", "X-Gateway-Secret",
            "X-Internal-Secret", "X-User-Id", "X-User-Email", "X-User-Full-Name", "X-Roles", "X-Token-Issuer");

    @Value("${gateway.secret}")
    private String gatewaySecret;

    @Value("${maithil.security.expose-docs:false}")
    private boolean exposeDocs;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getURI().getPath();

        // Block external access to internal service endpoints, actuator internals, and API docs in prod
        boolean isInternalPath = path.contains("/internal/");
        boolean isLoopback = exchange.getRequest().getRemoteAddress() != null
                && exchange.getRequest().getRemoteAddress().getAddress().isLoopbackAddress();
        boolean isAllowedInternalMetric = isLoopback && (path.startsWith("/actuator/metrics") || path.equals("/actuator/prometheus"));
        boolean isBlockedActuator = path.startsWith("/actuator") && !path.equals("/actuator/health")
                && !path.startsWith("/actuator/health/") && !isAllowedInternalMetric;
        boolean isBlockedDocs = !exposeDocs && (path.startsWith("/v3/api-docs") || path.startsWith("/swagger"));

        if (isInternalPath || isBlockedActuator || isBlockedDocs) {
            exchange.getResponse().setStatusCode(HttpStatus.FORBIDDEN);
            exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
            byte[] bytes = "{\"error\":\"FORBIDDEN\",\"message\":\"Endpoint not accessible via public gateway\"}"
                    .getBytes(StandardCharsets.UTF_8);
            return exchange.getResponse()
                    .writeWith(Mono.just(exchange.getResponse().bufferFactory().wrap(bytes)));
        }

        // Strip any client-supplied internal headers before adding the gateway-owned secret.
        ServerHttpRequest request = exchange.getRequest().mutate()
                .headers(headers -> CLIENT_FORBIDDEN_HEADERS.forEach(headers::remove))
                .header("X-Gateway-Secret", gatewaySecret)
                .build();

        return chain.filter(exchange.mutate().request(request).build());
    }

    @Override
    public int getOrder() {
        // Sabse pehle chalna chahiye (-1 priority)
        return -1;
    }
}
