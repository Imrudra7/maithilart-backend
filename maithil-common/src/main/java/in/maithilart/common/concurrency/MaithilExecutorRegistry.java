package in.maithilart.common.concurrency;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadPoolExecutor;

import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import in.maithilart.common.concurrency.DynamicThreadSizing.PoolWorkloadType;

/**
 * Central runtime registry providing live visibility and safe dynamic resizing
 * for all managed MaithilArt thread pools.
 */
public class MaithilExecutorRegistry {

	public record PoolSnapshot(
			String poolName,
			String workloadType,
			int corePoolSize,
			int maxPoolSize,
			int currentPoolSize,
			int activeThreads,
			int largestPoolSize,
			int queueSize,
			int queueRemainingCapacity,
			long completedTaskCount,
			int availableCpuCores,
			int configuredDbMaxPoolSize) {
	}

	private record ManagedPool(
			String name,
			PoolWorkloadType workloadType,
			ThreadPoolTaskExecutor executor) {
	}

	private final Map<String, ManagedPool> pools = new ConcurrentHashMap<>();
	private volatile ThreadPoolTaskScheduler scheduler;
	private final int configuredDbMaxPoolSize;

	public MaithilExecutorRegistry(int configuredDbMaxPoolSize) {
		this.configuredDbMaxPoolSize = configuredDbMaxPoolSize > 0 ? configuredDbMaxPoolSize : 10;
	}

	public void registerExecutor(String poolName, PoolWorkloadType workloadType, ThreadPoolTaskExecutor executor) {
		pools.put(poolName, new ManagedPool(poolName, workloadType, executor));
	}

	public void registerScheduler(ThreadPoolTaskScheduler scheduler) {
		this.scheduler = scheduler;
	}

	public int getOptimalThreadCount(PoolWorkloadType type) {
		return DynamicThreadSizing.resolveMaxThreads(type, 0, configuredDbMaxPoolSize);
	}

	public List<PoolSnapshot> getAllPoolSnapshots() {
		List<PoolSnapshot> snapshots = new ArrayList<>();
		List<String> keys = new ArrayList<>(pools.keySet());
		Collections.sort(keys);
		for (String key : keys) {
			snapshots.add(toSnapshot(pools.get(key)));
		}
		if (scheduler != null) {
			snapshots.add(new PoolSnapshot(
					"maithilTaskScheduler",
					PoolWorkloadType.SCHEDULER.name(),
					scheduler.getPoolSize(),
					scheduler.getScheduledThreadPoolExecutor().getMaximumPoolSize(),
					scheduler.getPoolSize(),
					scheduler.getActiveCount(),
					scheduler.getScheduledThreadPoolExecutor().getLargestPoolSize(),
					scheduler.getScheduledThreadPoolExecutor().getQueue().size(),
					scheduler.getScheduledThreadPoolExecutor().getQueue().remainingCapacity(),
					scheduler.getScheduledThreadPoolExecutor().getCompletedTaskCount(),
					DynamicThreadSizing.availableCores(),
					configuredDbMaxPoolSize));
		}
		return snapshots;
	}

	public PoolSnapshot getPoolSnapshot(String poolName) {
		ManagedPool pool = pools.get(poolName);
		if (pool == null) {
			throw new IllegalArgumentException("Unknown thread pool: " + poolName);
		}
		return toSnapshot(pool);
	}

	/**
	 * Dynamically resizes a managed pool within safe CPU and HikariCP DB ceilings.
	 */
	public PoolSnapshot resizePool(String poolName, int requestedCore, int requestedMax) {
		ManagedPool managed = pools.get(poolName);
		if (managed == null) {
			throw new IllegalArgumentException("Unknown thread pool: " + poolName);
		}
		int maxCeiling = managed.workloadType() == PoolWorkloadType.DB_READ
				? Math.max(2, configuredDbMaxPoolSize - 1)
				: 64;
		int safeMax = DynamicThreadSizing.clamp(requestedMax, 1, maxCeiling);
		int safeCore = DynamicThreadSizing.clamp(requestedCore, 1, safeMax);

		ThreadPoolTaskExecutor exec = managed.executor();
		// Expand max before core or shrink core before max so core <= max always holds
		if (safeMax >= exec.getCorePoolSize()) {
			exec.setMaxPoolSize(safeMax);
			exec.setCorePoolSize(safeCore);
		} else {
			exec.setCorePoolSize(safeCore);
			exec.setMaxPoolSize(safeMax);
		}
		return toSnapshot(managed);
	}

	public Map<String, Integer> getRecommendedThreadSummary() {
		Map<String, Integer> summary = new LinkedHashMap<>();
		for (PoolWorkloadType type : PoolWorkloadType.values()) {
			summary.put(type.name(), getOptimalThreadCount(type));
		}
		summary.put("AVAILABLE_CPU_CORES", DynamicThreadSizing.availableCores());
		summary.put("DB_MAX_POOL_SIZE", configuredDbMaxPoolSize);
		return summary;
	}

	private PoolSnapshot toSnapshot(ManagedPool managed) {
		ThreadPoolTaskExecutor exec = managed.executor();
		ThreadPoolExecutor raw = exec.getThreadPoolExecutor();
		return new PoolSnapshot(
				managed.name(),
				managed.workloadType().name(),
				exec.getCorePoolSize(),
				exec.getMaxPoolSize(),
				exec.getPoolSize(),
				exec.getActiveCount(),
				raw.getLargestPoolSize(),
				raw.getQueue().size(),
				raw.getQueue().remainingCapacity(),
				raw.getCompletedTaskCount(),
				DynamicThreadSizing.availableCores(),
				configuredDbMaxPoolSize);
	}
}
