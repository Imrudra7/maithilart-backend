package in.maithilart.gateway.ratelimit;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Mono;

@Component
public class RateLimitFilter implements GlobalFilter, Ordered {

	private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);

	private final RateLimitKeyGenerator keyGenerator;
	private final RateLimitService rateLimitService;
	private static final List<String> EXCLUDED_PATHS = List.of("/actuator", "/v3/api-docs", "/swagger-ui");
	private static final List<String> AUTH_STRICT_PATHS = List.of("/auth/login", "/auth/admin/login", "/auth/register");

	public RateLimitFilter(RateLimitKeyGenerator keyGenerator, RateLimitService rateLimitService) {
		this.keyGenerator = keyGenerator;
		this.rateLimitService = rateLimitService;
	}

	@SuppressWarnings({ "null"})
	@Override
	public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {

		String path = exchange.getRequest().getURI().getPath();
		log.debug("RateLimitFilter path={}", path);
		if (EXCLUDED_PATHS.stream().anyMatch(path::startsWith)) {
			return chain.filter(exchange);
		}

		String key = keyGenerator.generate(exchange);
		boolean isStrictAuth = AUTH_STRICT_PATHS.stream().anyMatch(path::equals);
		boolean allowed = isStrictAuth
				? rateLimitService.isAuthAllowed("auth:" + path + ":" + key)
				: rateLimitService.isAllowed(key);

		if (allowed) {
			return chain.filter(exchange);
		}

		log.warn("Rate limit exceeded for path={} key={}", path, key);

		exchange.getResponse().setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
		exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);

		String body = """
				{
				    "status":"FAILED",
				    "code":"RATE_LIMIT_EXCEEDED",
				    "message":"Too many requests. Please try again later."
				}
				""";

		return exchange.getResponse()
				.writeWith(extracted(exchange, body));
	}

	@SuppressWarnings("null")
	private Mono<DataBuffer> extracted(ServerWebExchange exchange,  String body) {
		return Mono.just(exchange.getResponse().bufferFactory().wrap(body.getBytes()));
	}

	@Override
	public int getOrder() {
		return -90;
	}
}