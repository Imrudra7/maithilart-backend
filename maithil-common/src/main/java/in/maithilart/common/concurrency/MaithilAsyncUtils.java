package in.maithilart.common.concurrency;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reusable structured-concurrency helpers backed by bounded Executor pools and CompletableFuture.
 */
public final class MaithilAsyncUtils {

	private static final Logger log = LoggerFactory.getLogger(MaithilAsyncUtils.class);

	private MaithilAsyncUtils() {
	}

	public record TaskOutcome<T, R>(T item, R result, Throwable error) {
		public boolean isSuccess() {
			return error == null;
		}
	}

	/**
	 * Executes tasks in parallel using the supplied executor with per-task timeouts and
	 * isolated per-item failure capture so one slow or failing item never drops the batch.
	 */
	public static <T, R> List<TaskOutcome<T, R>> fanOutCollect(
			Collection<T> items,
			Function<T, R> task,
			Executor executor,
			long timeoutMs) {
		if (items == null || items.isEmpty()) {
			return List.of();
		}
		long safeTimeout = Math.max(500L, timeoutMs);
		List<CompletableFuture<TaskOutcome<T, R>>> futures = new ArrayList<>(items.size());
		for (T item : items) {
			CompletableFuture<TaskOutcome<T, R>> future = CompletableFuture
					.supplyAsync(() -> task.apply(item), executor)
					.orTimeout(safeTimeout, TimeUnit.MILLISECONDS)
					.handle((res, err) -> new TaskOutcome<>(item, res, unwrap(err)));
			futures.add(future);
		}
		CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).join();
		List<TaskOutcome<T, R>> outcomes = new ArrayList<>(futures.size());
		for (CompletableFuture<TaskOutcome<T, R>> future : futures) {
			outcomes.add(future.join());
		}
		return outcomes;
	}

	/**
	 * Runs items grouped by entity key concurrently across distinct keys while preserving
	 * strict FIFO arrival ordering within each entity key.
	 */
	public static <T> void runKeyStriped(
			Collection<T> items,
			Function<T, String> keyExtractor,
			Consumer<T> itemHandler,
			Executor executor,
			long perKeyTimeoutMs) {
		if (items == null || items.isEmpty()) {
			return;
		}
		Map<String, List<T>> grouped = new LinkedHashMap<>();
		int fallbackIdx = 0;
		for (T item : items) {
			String key = keyExtractor != null ? keyExtractor.apply(item) : null;
			String effectiveKey = (key != null && !key.isBlank()) ? key : ("__anon_" + (fallbackIdx++));
			grouped.computeIfAbsent(effectiveKey, k -> new ArrayList<>()).add(item);
		}

		if (grouped.size() == 1) {
			for (T item : grouped.values().iterator().next()) {
				try {
					itemHandler.accept(item);
				} catch (Exception ex) {
					log.warn("Key-striped item handler error: {}", ex.getMessage(), ex);
				}
			}
			return;
		}

		long safeTimeout = Math.max(1000L, perKeyTimeoutMs);
		List<CompletableFuture<Void>> futures = new ArrayList<>(grouped.size());
		for (Map.Entry<String, List<T>> entry : grouped.entrySet()) {
			List<T> bucket = entry.getValue();
			CompletableFuture<Void> future = CompletableFuture
					.runAsync(() -> {
						for (T element : bucket) {
							try {
								itemHandler.accept(element);
							} catch (Exception ex) {
								log.warn("Key-striped item failed for key={}: {}", entry.getKey(), ex.getMessage(), ex);
							}
						}
					}, executor)
					.orTimeout(safeTimeout * Math.max(1, bucket.size()), TimeUnit.MILLISECONDS)
					.exceptionally(ex -> {
						log.error("Key-striped bucket timed out/failed for key={}: {}",
								entry.getKey(), unwrap(ex).getMessage());
						return null;
					});
			futures.add(future);
		}
		CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).join();
	}

	private static Throwable unwrap(Throwable err) {
		if (err == null) {
			return null;
		}
		if (err.getCause() != null && (err instanceof java.util.concurrent.CompletionException
				|| err instanceof java.util.concurrent.ExecutionException)) {
			return err.getCause();
		}
		return err;
	}
}
