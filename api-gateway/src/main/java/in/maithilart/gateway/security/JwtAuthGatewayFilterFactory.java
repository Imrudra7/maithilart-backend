package in.maithilart.gateway.security;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.data.redis.core.ReactiveRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import io.jsonwebtoken.Claims;
import reactor.core.publisher.Mono;

@Component
// 1. AbstractGatewayFilterFactory extend karna zaroori hai
public class JwtAuthGatewayFilterFactory extends AbstractGatewayFilterFactory<JwtAuthGatewayFilterFactory.Config> {
	private static final Logger log = LoggerFactory.getLogger(JwtAuthGatewayFilterFactory.class);
	private static final List<String> TRUSTED_HEADERS = List.of("X-Gateway-Auth", "X-Internal-Secret", "X-User-Id",
			"X-User-Email", "X-User-Full-Name", "X-Roles", "X-Token-Issuer");
	private final JwtService jwtService;
	private final ReactiveRedisTemplate<String, String> redisTemplate;

	public JwtAuthGatewayFilterFactory(JwtService jwtService, ReactiveRedisTemplate<String, String> redisTemplate) {
		super(Config.class); // 2. Config class pass karna zaroori hai
		this.jwtService = jwtService;
		this.redisTemplate = redisTemplate;

	}

	private boolean shouldNotFilter(ServerWebExchange exchange) {
		String path = exchange.getRequest().getURI().getPath();

		// Infra / swagger ko skip
		return path.startsWith("/swagger") || path.startsWith("/v3/api-docs") || path.startsWith("/actuator");
	}

	@SuppressWarnings({ "null", "unchecked" })
	@Override
	public GatewayFilter apply(Config config) {

		log.debug("Initializing JwtAuth gateway filter");

		return (exchange, chain) -> {
			if (shouldNotFilter(exchange)) {
				return chain.filter(exchange);
			}
			ServerHttpRequest request = exchange.getRequest();
			String token = null;
			String authHeader = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);

			if (authHeader != null && authHeader.startsWith("Bearer ")) {
				token = authHeader.substring(7);
			}
			if (token == null && request.getCookies().getFirst("accessToken") != null) {
				token = request.getCookies().getFirst("accessToken").getValue();
			}

			if (token == null) {
				log.debug("No token found in Header or Cookie");
				return unauthorized(exchange);
			}

			final String finalToken = token;
			final Claims claims;
			final String jti;

			try {
				claims = jwtService.validateAndGetClaims(finalToken);
				jti = claims.getId();
			} catch (Exception e) {
				log.debug("Invalid JWT received. Rejecting request.");
				return unauthorized(exchange);
			}

			if (jti == null || jti.isBlank()) {
				log.debug("JWT missing jti. Rejecting request.");
				return unauthorized(exchange);
			}

			return redisTemplate.hasKey(jti).onErrorResume(ex -> {
				log.warn("Redis unavailable during token blacklist check; failing open for jti={}: {}", jti,
						ex.getMessage());
				return Mono.just(false);
			}).flatMap(isBlacklisted -> {

				if (isBlacklisted != null && isBlacklisted) {
					return unauthorized(exchange);
				}

				try {
					ServerHttpRequest.Builder builder = request.mutate();
					builder.headers(headers -> TRUSTED_HEADERS.forEach(headers::remove));

					builder.header("X-Gateway-Auth", "verified");
					builder.header("X-User-Id", claims.getSubject());
					builder.header("X-User-Email", claims.get("email", String.class));
					builder.header("X-User-Full-Name", claims.get("fullName", String.class));
					builder.header("X-Token-Issuer", claims.getIssuer());

					List<String> roles = claims.get("roles", List.class);
					String rolesStr = roles != null ? String.join(",", roles) : "";
					if (roles != null) {
						builder.header("X-Roles", rolesStr);
					}

					recordLivePresenceAsync(
							claims.getSubject(),
							claims.get("email", String.class),
							claims.get("fullName", String.class),
							rolesStr,
							request.getURI().getPath(),
							resolveClientIp(request));

					return chain.filter(exchange.mutate().request(builder.build()).build());

				} catch (Exception e) {
					return unauthorized(exchange);
				}

			});
		};
	}

	private Mono<Void> unauthorized(ServerWebExchange exchange) {
		exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
		return exchange.getResponse().setComplete();
	}

	private void recordLivePresenceAsync(String userId, String email, String fullName, String roles, String path, String ip) {
		if (userId == null || userId.isBlank()) {
			return;
		}
		long now = System.currentTimeMillis();
		String metaJson = String.format(
				"{\"userId\":\"%s\",\"email\":\"%s\",\"fullName\":\"%s\",\"roles\":\"%s\",\"lastPath\":\"%s\",\"lastEvent\":\"API_CALL\",\"ipAddress\":\"%s\",\"lastSeenAt\":\"%s\"}",
				escapeJson(userId), escapeJson(email), escapeJson(fullName), escapeJson(roles),
				escapeJson(path), escapeJson(ip), java.time.Instant.ofEpochMilli(now).toString());

		redisTemplate.opsForZSet().add("live:users:active", userId, now)
				.then(redisTemplate.opsForValue().set("live:user:meta:" + userId, metaJson, java.time.Duration.ofMinutes(5)))
				.onErrorResume(ex -> Mono.empty())
				.subscribe();
	}

	private String resolveClientIp(ServerHttpRequest req) {
		String cfIp = req.getHeaders().getFirst("CF-Connecting-IP");
		if (cfIp != null && !cfIp.isBlank()) {
			return cfIp.trim();
		}
		String xff = req.getHeaders().getFirst("X-Forwarded-For");
		if (xff != null && !xff.isBlank()) {
			return xff.split(",")[0].trim();
		}
		return req.getRemoteAddress() != null ? req.getRemoteAddress().getAddress().getHostAddress() : "";
	}

	private String escapeJson(String s) {
		if (s == null) return "";
		return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ");
	}

	public static class Config {
		// Config placeholder
	}
}
