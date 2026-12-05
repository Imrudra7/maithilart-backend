package in.maithilart.common.concurrency;

/**
 * Dynamic thread pool calculator that adapts concurrency to available CPU cores
 * and configured HikariCP DB pool limits.
 */
public final class DynamicThreadSizing {

	private DynamicThreadSizing() {
	}

	public enum PoolWorkloadType {
		DB_READ,
		INTERNAL_IO,
		EXTERNAL_HTTP,
		SCHEDULER
	}

	public static int availableCores() {
		return Math.max(2, Runtime.getRuntime().availableProcessors());
	}

	public static int clamp(int value, int min, int max) {
		return Math.max(min, Math.min(max, value));
	}

	public static int resolveMaxThreads(PoolWorkloadType type, int configuredMax, int hikariMaxPool) {
		int cores = availableCores();
		int effectiveHikari = hikariMaxPool > 0 ? hikariMaxPool : 10;

		int computed = switch (type) {
			// Reserve >= 50% of HikariCP connections for transactional user write requests.
			case DB_READ -> clamp((int) Math.floor(effectiveHikari * 0.50d), 2, 6);
			case INTERNAL_IO -> clamp(cores, 4, 16);
			case EXTERNAL_HTTP -> clamp(cores * 2, 6, 24);
			case SCHEDULER -> clamp(cores / 2, 3, 6);
		};

		if (configuredMax > 0) {
			return type == PoolWorkloadType.DB_READ
					? clamp(configuredMax, 1, Math.max(2, effectiveHikari - 1))
					: clamp(configuredMax, 1, 64);
		}
		return computed;
	}

	public static int resolveCoreThreads(PoolWorkloadType type, int configuredCore, int resolvedMax) {
		if (configuredCore > 0) {
			return clamp(configuredCore, 1, resolvedMax);
		}
		int computed = switch (type) {
			case DB_READ -> Math.max(2, resolvedMax / 2);
			case INTERNAL_IO -> Math.max(2, resolvedMax / 2);
			case EXTERNAL_HTTP -> Math.max(4, resolvedMax / 2);
			case SCHEDULER -> resolvedMax;
		};
		return clamp(computed, 1, resolvedMax);
	}
}
