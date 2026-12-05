package in.maithilart.common.concurrency;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import in.maithilart.common.concurrency.DynamicThreadSizing.PoolWorkloadType;
import in.maithilart.common.concurrency.MaithilAsyncUtils.TaskOutcome;
import in.maithilart.common.concurrency.MaithilExecutorRegistry.PoolSnapshot;

class MaithilConcurrencyTest {

	private ThreadPoolTaskExecutor createTestExecutor(String prefix, int core, int max, int queue) {
		ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
		executor.setThreadNamePrefix(prefix);
		executor.setCorePoolSize(core);
		executor.setMaxPoolSize(max);
		executor.setQueueCapacity(queue);
		executor.setTaskDecorator(new MdcContextTaskDecorator());
		executor.initialize();
		return executor;
	}

	@Test
	void dynamicThreadSizingRespectsDbSafetyCeilingAndScalesIoPools() {
		int cores = DynamicThreadSizing.availableCores();
		assertTrue(cores >= 2, "Available cores must be normalized to at least 2");

		// DB_READ never exceeds 50% of Hikari max automatically, and explicit overrides cannot starve Hikari
		int autoDb = DynamicThreadSizing.resolveMaxThreads(PoolWorkloadType.DB_READ, 0, 10);
		assertEquals(5, autoDb);

		int clampedOverrideDb = DynamicThreadSizing.resolveMaxThreads(PoolWorkloadType.DB_READ, 50, 10);
		assertEquals(9, clampedOverrideDb, "Override on DB_READ must stay <= hikariMaxPool - 1");

		int ioMax = DynamicThreadSizing.resolveMaxThreads(PoolWorkloadType.INTERNAL_IO, 0, 10);
		int httpMax = DynamicThreadSizing.resolveMaxThreads(PoolWorkloadType.EXTERNAL_HTTP, 0, 10);
		assertTrue(ioMax >= 4 && ioMax <= 16);
		assertTrue(httpMax >= 6 && httpMax <= 24);
		assertTrue(httpMax >= ioMax);
	}

	@Test
	void registryProvidesSnapshotsOptimalRecommendationsAndSafeDynamicResize() {
		ThreadPoolTaskExecutor dbExec = createTestExecutor("test-db-", 2, 5, 50);
		ThreadPoolTaskExecutor httpExec = createTestExecutor("test-http-", 4, 12, 100);
		try {
			MaithilExecutorRegistry registry = new MaithilExecutorRegistry(10);
			registry.registerExecutor("maithilDbReadExecutor", PoolWorkloadType.DB_READ, dbExec);
			registry.registerExecutor("maithilHttpIoExecutor", PoolWorkloadType.EXTERNAL_HTTP, httpExec);

			Map<String, Integer> summary = registry.getRecommendedThreadSummary();
			assertEquals(10, summary.get("DB_MAX_POOL_SIZE"));
			assertEquals(5, registry.getOptimalThreadCount(PoolWorkloadType.DB_READ));

			// Attempt to resize DB_READ above Hikari ceiling (10 - 1 = 9) should safely clamp to 9
			PoolSnapshot dbResized = registry.resizePool("maithilDbReadExecutor", 6, 30);
			assertEquals(6, dbResized.corePoolSize());
			assertEquals(9, dbResized.maxPoolSize());

			// Shrink core & max cleanly without violating ThreadPoolExecutor invariant (core <= max)
			PoolSnapshot dbShrunk = registry.resizePool("maithilDbReadExecutor", 2, 4);
			assertEquals(2, dbShrunk.corePoolSize());
			assertEquals(4, dbShrunk.maxPoolSize());

			// Expand HTTP pool dynamically
			PoolSnapshot httpResized = registry.resizePool("maithilHttpIoExecutor", 6, 20);
			assertEquals(6, httpResized.corePoolSize());
			assertEquals(20, httpResized.maxPoolSize());

			assertEquals(2, registry.getAllPoolSnapshots().size());
			assertThrows(IllegalArgumentException.class, () -> registry.getPoolSnapshot("unknownPool"));
		} finally {
			dbExec.shutdown();
			httpExec.shutdown();
		}
	}

	@Test
	void mdcContextPropagatesAcrossWorkerThreadsAndCleansUpAfterExecution() {
		ThreadPoolTaskExecutor executor = createTestExecutor("test-mdc-", 2, 2, 20);
		try {
			MDC.put("traceId", "trace-xyz-123");
			List<TaskOutcome<String, String>> outcomes = MaithilAsyncUtils.fanOutCollect(
					List.of("item-1"),
					item -> MDC.get("traceId") + ":" + item,
					executor,
					3000L);
			assertEquals(1, outcomes.size());
			assertTrue(outcomes.get(0).isSuccess());
			assertEquals("trace-xyz-123:item-1", outcomes.get(0).result());

			// Verify caller clears MDC and worker does not retain stale caller traceId
			MDC.clear();
			List<TaskOutcome<String, String>> cleanOutcomes = MaithilAsyncUtils.fanOutCollect(
					List.of("item-2"),
					item -> String.valueOf(MDC.get("traceId")),
					executor,
					3000L);
			assertEquals("null", cleanOutcomes.get(0).result());
		} finally {
			MDC.clear();
			executor.shutdown();
		}
	}

	@Test
	void fanOutCollectIsolatesFailuresAndTimeoutsWithoutDroppingHealthyItems() {
		ThreadPoolTaskExecutor executor = createTestExecutor("test-fanout-", 3, 3, 20);
		try {
			List<String> inputs = List.of("fast", "boom", "slow");
			List<TaskOutcome<String, String>> outcomes = MaithilAsyncUtils.fanOutCollect(
					inputs,
					item -> {
						if ("boom".equals(item)) {
							throw new IllegalStateException("simulated failure");
						}
						if ("slow".equals(item)) {
							try {
								Thread.sleep(800L);
							} catch (InterruptedException ie) {
								Thread.currentThread().interrupt();
							}
						}
						return "ok:" + item;
					},
					executor,
					500L);

			assertEquals(3, outcomes.size());
			assertTrue(outcomes.get(0).isSuccess());
			assertEquals("ok:fast", outcomes.get(0).result());

			assertFalse(outcomes.get(1).isSuccess());
			assertTrue(outcomes.get(1).error() instanceof IllegalStateException);
			assertNull(outcomes.get(1).result());

			assertFalse(outcomes.get(2).isSuccess());
			assertTrue(outcomes.get(2).error() instanceof TimeoutException);
		} finally {
			executor.shutdown();
		}
	}

	@Test
	void runKeyStripedPreservesPerKeyFifoOrderWhileRunningDistinctKeysConcurrently() {
		ThreadPoolTaskExecutor executor = createTestExecutor("test-stripe-", 4, 4, 50);
		try {
			record EventItem(String entityId, int seq) {
			}

			List<EventItem> batch = List.of(
					new EventItem("order-A", 1),
					new EventItem("order-B", 1),
					new EventItem("order-C", 1),
					new EventItem("order-A", 2),
					new EventItem("order-B", 2),
					new EventItem("order-A", 3),
					new EventItem("order-C", 2),
					new EventItem("order-D", 1));

			Map<String, List<Integer>> observedOrder = new ConcurrentHashMap<>();
			Set<String> workerThreads = Collections.newSetFromMap(new ConcurrentHashMap<>());
			AtomicInteger inFlight = new AtomicInteger(0);
			AtomicInteger maxInFlight = new AtomicInteger(0);
			ConcurrentLinkedQueue<String> orderAEvents = new ConcurrentLinkedQueue<>();

			MaithilAsyncUtils.runKeyStriped(
					batch,
					EventItem::entityId,
					item -> {
						int current = inFlight.incrementAndGet();
						maxInFlight.accumulateAndGet(current, Math::max);
						workerThreads.add(Thread.currentThread().getName());
						try {
							Thread.sleep(60L);
						} catch (InterruptedException ie) {
							Thread.currentThread().interrupt();
						} finally {
							inFlight.decrementAndGet();
						}
						observedOrder.computeIfAbsent(item.entityId(), k -> Collections.synchronizedList(new ArrayList<>()))
								.add(item.seq());
						if ("order-A".equals(item.entityId())) {
							orderAEvents.add("A-" + item.seq());
						}
					},
					executor,
					5000L);

			assertEquals(List.of(1, 2, 3), observedOrder.get("order-A"));
			assertEquals(List.of(1, 2), observedOrder.get("order-B"));
			assertEquals(List.of(1, 2), observedOrder.get("order-C"));
			assertEquals(List.of(1), observedOrder.get("order-D"));
			assertEquals(List.of("A-1", "A-2", "A-3"), new ArrayList<>(orderAEvents));
			assertTrue(maxInFlight.get() >= 2, "Expected distinct entity keys to run concurrently");
			assertTrue(workerThreads.size() >= 2, "Expected multiple worker threads to process distinct keys");
		} finally {
			executor.shutdown();
		}
	}
}
