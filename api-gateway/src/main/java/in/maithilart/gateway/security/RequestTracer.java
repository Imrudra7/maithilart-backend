package in.maithilart.gateway.security;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import in.maithilart.common.constants.MaithilConstants;
import reactor.core.publisher.Mono;

@Component
public class RequestTracer implements GlobalFilter, Ordered {

	private static final Logger log = LoggerFactory.getLogger(RequestTracer.class);

	@Override
	public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {

		String correlationId = exchange.getRequest().getHeaders().getFirst(MaithilConstants.CORRELATION_ID_HEADER);

		if (correlationId != null && !correlationId.isBlank()) {
			try {
				UUID.fromString(correlationId);
			} catch (IllegalArgumentException ex) {
				correlationId = null;
			}
		}

		if (correlationId == null) {
			correlationId = UUID.randomUUID().toString();
		}

		final String traceId = correlationId;
		final String method = exchange.getRequest().getMethod().name();
		final String path = exchange.getRequest().getURI().getRawPath();
		final long startMs = System.currentTimeMillis();

		// Propagate trace ID and caller service downstream
		ServerHttpRequest request = exchange.getRequest().mutate()
				.header(MaithilConstants.CORRELATION_ID_HEADER, traceId)
				.header(MaithilConstants.CALLER_SERVICE_HEADER, "api-gateway")
				.header(MaithilConstants.REQUEST_START_TIME, String.valueOf(startMs))
				.build();

		// Echo trace header on response for easy client correlation
		exchange.getResponse().getHeaders().set(MaithilConstants.CORRELATION_ID_HEADER, traceId);

		MDC.put(MaithilConstants.MDC_KEY, traceId);
		MDC.put("caller", "edge");
		try {
			log.info("==> API IN  {} {} | caller=edge | trace={}", method, path, traceId);
		} finally {
			MDC.remove(MaithilConstants.MDC_KEY);
			MDC.remove("caller");
		}

		return chain.filter(exchange.mutate().request(request).build())
				.doFinally(signalType -> {
					long elapsed = System.currentTimeMillis() - startMs;
					var statusCode = exchange.getResponse().getStatusCode();
					int status = statusCode != null ? statusCode.value() : 200;
					MDC.put(MaithilConstants.MDC_KEY, traceId);
					MDC.put("caller", "edge");
					try {
						if (status >= 500) {
							log.error("<== API OUT {} {} | status={} | time={} ms | signal={}",
									method, path, status, elapsed, signalType);
						} else if (status >= 400 || elapsed >= 1000) {
							log.warn("<== API OUT {} {} | status={} | time={} ms | signal={}",
									method, path, status, elapsed, signalType);
						} else {
							log.info("<== API OUT {} {} | status={} | time={} ms",
									method, path, status, elapsed);
						}
					} finally {
						MDC.remove(MaithilConstants.MDC_KEY);
						MDC.remove("caller");
					}
				});
	}

	@Override
	public int getOrder() {
		return Ordered.HIGHEST_PRECEDENCE;
	}
}
