package in.maithilart.common.concurrency;

import java.util.concurrent.ThreadPoolExecutor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import in.maithilart.common.concurrency.DynamicThreadSizing.PoolWorkloadType;

/**
 * Shared dynamic thread-pool auto-configuration for all MaithilArt servlet microservices.
 * Leaves reactive WebFlux services (api-gateway) untouched.
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = Type.SERVLET)
@ConditionalOnProperty(prefix = "maithil.concurrency", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(MaithilConcurrencyProperties.class)
public class MaithilConcurrencyAutoConfiguration {

	private static final Logger log = LoggerFactory.getLogger(MaithilConcurrencyAutoConfiguration.class);

	@Bean
	public MdcContextTaskDecorator mdcContextTaskDecorator() {
		return new MdcContextTaskDecorator();
	}

	@Bean
	@ConditionalOnMissingBean
	public MaithilExecutorRegistry maithilExecutorRegistry(
			MaithilConcurrencyProperties props,
			@Value("${spring.datasource.hikari.maximum-pool-size:${DB_MAX_POOL_SIZE:10}}") int hikariMaxPool) {
		int effectiveDbMax = props.getDbMaxPoolSize() > 0 && props.getDbMaxPoolSize() != 10
				? props.getDbMaxPoolSize()
				: hikariMaxPool;
		return new MaithilExecutorRegistry(effectiveDbMax);
	}

	@Bean(name = "applicationTaskExecutor")
	@ConditionalOnMissingBean(name = "applicationTaskExecutor")
	public ThreadPoolTaskExecutor applicationTaskExecutor(
			MaithilConcurrencyProperties props,
			MdcContextTaskDecorator mdcDecorator,
			MaithilExecutorRegistry registry,
			@Value("${spring.task.execution.pool.core-size:0}") int springCore,
			@Value("${spring.task.execution.pool.max-size:0}") int springMax,
			@Value("${spring.task.execution.pool.queue-capacity:100}") int springQueue,
			@Value("${spring.datasource.hikari.maximum-pool-size:${DB_MAX_POOL_SIZE:10}}") int hikariMaxPool) {
		int reqMax = springMax > 0 ? springMax : props.getInternalIoMaxThreads();
		int reqCore = springCore > 0 ? springCore : props.getInternalIoCoreThreads();
		int max = DynamicThreadSizing.resolveMaxThreads(PoolWorkloadType.INTERNAL_IO, reqMax, hikariMaxPool);
		int core = DynamicThreadSizing.resolveCoreThreads(PoolWorkloadType.INTERNAL_IO, reqCore, max);
		ThreadPoolTaskExecutor executor = buildExecutor(
				"mh-async-", core, max, Math.max(10, springQueue),
				props.getAwaitTerminationSeconds(), mdcDecorator);
		registry.registerExecutor("applicationTaskExecutor", PoolWorkloadType.INTERNAL_IO, executor);
		return executor;
	}

	@Bean(name = "maithilDbReadExecutor")
	public ThreadPoolTaskExecutor maithilDbReadExecutor(
			MaithilConcurrencyProperties props,
			MdcContextTaskDecorator mdcDecorator,
			MaithilExecutorRegistry registry,
			@Value("${spring.datasource.hikari.maximum-pool-size:${DB_MAX_POOL_SIZE:10}}") int hikariMaxPool) {
		int max = DynamicThreadSizing.resolveMaxThreads(PoolWorkloadType.DB_READ, props.getDbReadMaxThreads(), hikariMaxPool);
		int core = DynamicThreadSizing.resolveCoreThreads(PoolWorkloadType.DB_READ, props.getDbReadCoreThreads(), max);
		ThreadPoolTaskExecutor executor = buildExecutor(
				"mh-db-read-", core, max, props.getDbReadQueueCapacity(),
				props.getAwaitTerminationSeconds(), mdcDecorator);
		registry.registerExecutor("maithilDbReadExecutor", PoolWorkloadType.DB_READ, executor);
		log.info("Initialized maithilDbReadExecutor core={} max={} (hikariMax={})", core, max, hikariMaxPool);
		return executor;
	}

	@Bean(name = "maithilInternalIoExecutor")
	public ThreadPoolTaskExecutor maithilInternalIoExecutor(
			MaithilConcurrencyProperties props,
			MdcContextTaskDecorator mdcDecorator,
			MaithilExecutorRegistry registry,
			@Value("${spring.datasource.hikari.maximum-pool-size:${DB_MAX_POOL_SIZE:10}}") int hikariMaxPool) {
		int max = DynamicThreadSizing.resolveMaxThreads(PoolWorkloadType.INTERNAL_IO, props.getInternalIoMaxThreads(), hikariMaxPool);
		int core = DynamicThreadSizing.resolveCoreThreads(PoolWorkloadType.INTERNAL_IO, props.getInternalIoCoreThreads(), max);
		ThreadPoolTaskExecutor executor = buildExecutor(
				"mh-internal-io-", core, max, props.getInternalIoQueueCapacity(),
				props.getAwaitTerminationSeconds(), mdcDecorator);
		registry.registerExecutor("maithilInternalIoExecutor", PoolWorkloadType.INTERNAL_IO, executor);
		log.info("Initialized maithilInternalIoExecutor core={} max={} (cores={})",
				core, max, DynamicThreadSizing.availableCores());
		return executor;
	}

	@Bean(name = "maithilHttpIoExecutor")
	public ThreadPoolTaskExecutor maithilHttpIoExecutor(
			MaithilConcurrencyProperties props,
			MdcContextTaskDecorator mdcDecorator,
			MaithilExecutorRegistry registry,
			@Value("${spring.datasource.hikari.maximum-pool-size:${DB_MAX_POOL_SIZE:10}}") int hikariMaxPool) {
		int max = DynamicThreadSizing.resolveMaxThreads(PoolWorkloadType.EXTERNAL_HTTP, props.getHttpIoMaxThreads(), hikariMaxPool);
		int core = DynamicThreadSizing.resolveCoreThreads(PoolWorkloadType.EXTERNAL_HTTP, props.getHttpIoCoreThreads(), max);
		ThreadPoolTaskExecutor executor = buildExecutor(
				"mh-http-io-", core, max, props.getHttpIoQueueCapacity(),
				props.getAwaitTerminationSeconds(), mdcDecorator);
		registry.registerExecutor("maithilHttpIoExecutor", PoolWorkloadType.EXTERNAL_HTTP, executor);
		log.info("Initialized maithilHttpIoExecutor core={} max={} (cores={})",
				core, max, DynamicThreadSizing.availableCores());
		return executor;
	}

	@Bean(name = "taskScheduler")
	@ConditionalOnMissingBean(name = "taskScheduler")
	public ThreadPoolTaskScheduler maithilTaskScheduler(
			MaithilConcurrencyProperties props,
			MaithilExecutorRegistry registry,
			@Value("${spring.datasource.hikari.maximum-pool-size:${DB_MAX_POOL_SIZE:10}}") int hikariMaxPool) {
		int poolSize = DynamicThreadSizing.resolveMaxThreads(PoolWorkloadType.SCHEDULER, props.getSchedulerPoolSize(), hikariMaxPool);
		ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
		scheduler.setPoolSize(poolSize);
		scheduler.setThreadNamePrefix("mh-sched-");
		scheduler.setWaitForTasksToCompleteOnShutdown(true);
		scheduler.setAwaitTerminationSeconds(props.getAwaitTerminationSeconds());
		scheduler.initialize();
		registry.registerScheduler(scheduler);
		log.info("Initialized maithilTaskScheduler poolSize={}", poolSize);
		return scheduler;
	}

	private ThreadPoolTaskExecutor buildExecutor(
			String prefix,
			int core,
			int max,
			int queueCapacity,
			int awaitTerminationSeconds,
			MdcContextTaskDecorator decorator) {
		ThreadPoolTaskExecutor exec = new ThreadPoolTaskExecutor();
		exec.setThreadNamePrefix(prefix);
		exec.setCorePoolSize(core);
		exec.setMaxPoolSize(max);
		exec.setQueueCapacity(Math.max(10, queueCapacity));
		exec.setKeepAliveSeconds(60);
		exec.setAllowCoreThreadTimeOut(true);
		exec.setTaskDecorator(decorator);
		exec.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
		exec.setWaitForTasksToCompleteOnShutdown(true);
		exec.setAwaitTerminationSeconds(awaitTerminationSeconds);
		exec.initialize();
		return exec;
	}
}
