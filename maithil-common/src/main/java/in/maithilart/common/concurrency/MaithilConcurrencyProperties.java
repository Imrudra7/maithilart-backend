package in.maithilart.common.concurrency;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Dynamic concurrency configuration shared across all MaithilArt servlet microservices.
 * Values of 0 trigger automatic sizing via {@link DynamicThreadSizing}.
 */
@ConfigurationProperties(prefix = "maithil.concurrency")
public class MaithilConcurrencyProperties {

	private boolean enabled = true;
	private int dbMaxPoolSize = 10;

	private int dbReadCoreThreads = 0;
	private int dbReadMaxThreads = 0;
	private int dbReadQueueCapacity = 100;

	private int internalIoCoreThreads = 0;
	private int internalIoMaxThreads = 0;
	private int internalIoQueueCapacity = 250;

	private int httpIoCoreThreads = 0;
	private int httpIoMaxThreads = 0;
	private int httpIoQueueCapacity = 400;

	private int schedulerPoolSize = 0;
	private long defaultTaskTimeoutMs = 15000L;
	private int awaitTerminationSeconds = 30;

	public boolean isEnabled() {
		return enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public int getDbMaxPoolSize() {
		return dbMaxPoolSize;
	}

	public void setDbMaxPoolSize(int dbMaxPoolSize) {
		this.dbMaxPoolSize = dbMaxPoolSize;
	}

	public int getDbReadCoreThreads() {
		return dbReadCoreThreads;
	}

	public void setDbReadCoreThreads(int dbReadCoreThreads) {
		this.dbReadCoreThreads = dbReadCoreThreads;
	}

	public int getDbReadMaxThreads() {
		return dbReadMaxThreads;
	}

	public void setDbReadMaxThreads(int dbReadMaxThreads) {
		this.dbReadMaxThreads = dbReadMaxThreads;
	}

	public int getDbReadQueueCapacity() {
		return dbReadQueueCapacity;
	}

	public void setDbReadQueueCapacity(int dbReadQueueCapacity) {
		this.dbReadQueueCapacity = dbReadQueueCapacity;
	}

	public int getInternalIoCoreThreads() {
		return internalIoCoreThreads;
	}

	public void setInternalIoCoreThreads(int internalIoCoreThreads) {
		this.internalIoCoreThreads = internalIoCoreThreads;
	}

	public int getInternalIoMaxThreads() {
		return internalIoMaxThreads;
	}

	public void setInternalIoMaxThreads(int internalIoMaxThreads) {
		this.internalIoMaxThreads = internalIoMaxThreads;
	}

	public int getInternalIoQueueCapacity() {
		return internalIoQueueCapacity;
	}

	public void setInternalIoQueueCapacity(int internalIoQueueCapacity) {
		this.internalIoQueueCapacity = internalIoQueueCapacity;
	}

	public int getHttpIoCoreThreads() {
		return httpIoCoreThreads;
	}

	public void setHttpIoCoreThreads(int httpIoCoreThreads) {
		this.httpIoCoreThreads = httpIoCoreThreads;
	}

	public int getHttpIoMaxThreads() {
		return httpIoMaxThreads;
	}

	public void setHttpIoMaxThreads(int httpIoMaxThreads) {
		this.httpIoMaxThreads = httpIoMaxThreads;
	}

	public int getHttpIoQueueCapacity() {
		return httpIoQueueCapacity;
	}

	public void setHttpIoQueueCapacity(int httpIoQueueCapacity) {
		this.httpIoQueueCapacity = httpIoQueueCapacity;
	}

	public int getSchedulerPoolSize() {
		return schedulerPoolSize;
	}

	public void setSchedulerPoolSize(int schedulerPoolSize) {
		this.schedulerPoolSize = schedulerPoolSize;
	}

	public long getDefaultTaskTimeoutMs() {
		return defaultTaskTimeoutMs;
	}

	public void setDefaultTaskTimeoutMs(long defaultTaskTimeoutMs) {
		this.defaultTaskTimeoutMs = defaultTaskTimeoutMs;
	}

	public int getAwaitTerminationSeconds() {
		return awaitTerminationSeconds;
	}

	public void setAwaitTerminationSeconds(int awaitTerminationSeconds) {
		this.awaitTerminationSeconds = awaitTerminationSeconds;
	}
}
