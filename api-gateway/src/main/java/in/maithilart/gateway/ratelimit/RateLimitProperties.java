package in.maithilart.gateway.ratelimit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class RateLimitProperties {

	@Value("${maithil.rate-limit.max-requests:30000}")
	private long max_requests;
	@Value("${maithil.rate-limit.window:60}")
	private long window;
	@Value("${maithil.rate-limit.auth-max-requests:15}")
	private long authMaxRequests;
	@Value("${maithil.rate-limit.auth-window:15}")
	private long authWindow;

	public long getMaxRequests() {
		return max_requests;
	}

	public long getWindow() {
		return window;
	}

	public long getAuthMaxRequests() {
		return authMaxRequests;
	}

	public long getAuthWindow() {
		return authWindow;
	}
}
