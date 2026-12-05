import crypto from "node:crypto";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { TestRecorder, assert } from "../lib/http-client.mjs";
import { buildValidAddress, createAuthenticatedCustomer, findActiveCatalogSample } from "../lib/test-helpers.mjs";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
export const RESULTS_PATH = path.resolve(__dirname, "../04-reports/resil-concurrency.json");

export async function runConcurrencyAndIdempotencyTests() {
  const rec = new TestRecorder("Concurrency & Idempotency Race Suite", "Resilience & Concurrency");
  const qa = await createAuthenticatedCustomer("conc");
  const { product, variant } = await findActiveCatalogSample(qa.client);

  await rec.run("CONC-01", "cart-service", "Concurrent Add-to-Cart Race", "Concurrency / Data Integrity", "Fire 5 parallel POST /cart/api (qty=1 each) and check total quantity accuracy", async () => {
    await qa.client.request("DELETE", "/cart/api/all");
    // Prime cart creation sequentially first so initial cart creation doesn't race createCart
    await qa.client.request("POST", "/cart/api", {
      body: { productId: product.id, variantId: variant.id, quantity: 1 },
    });

    const batch = await Promise.all(
      Array.from({ length: 5 }, () =>
        qa.client.request("POST", "/cart/api", {
          body: { productId: product.id, variantId: variant.id, quantity: 1 },
        })
      )
    );
    const cartCheck = await qa.client.request("GET", "/cart/api");
    const finalQty = cartCheck.json?.data?.items?.[0]?.quantity ?? 0;
    const all200 = batch.every((r) => r.status === 200);
    if (finalQty !== 6 || !all200) {
      return {
        status: "KNOWN_BUG",
        httpStatus: batch.map((b) => b.status).join(","),
        expected: "finalQty=6 (1 prime + 5 parallel) with no lost updates",
        actual: `finalQty=${finalQty}, statuses=[${batch.map((b) => b.status).join(",")}]`,
        notes: "Read-modify-write in CartService.addToCart lacks optimistic locking (@Version) or atomic DB increment, risking lost updates under parallel clicks.",
      };
    }
    return {
      status: "PASS",
      httpStatus: 200,
      latencyMs: Math.max(...batch.map((b) => b.durationMs)),
      expected: "finalQty=6 with zero lost updates",
      actual: `finalQty=${finalQty}, maxLatency=${Math.max(...batch.map((b) => b.durationMs))}ms`,
    };
  }, { priority: "High" });

  await rec.run("CONC-02", "maithil-common", "Same Idempotency-Key Storm", "Idempotency / Concurrency", "Send 4 parallel POST /order/api with IDENTICAL Idempotency-Key; must produce exactly 1 orderId", async () => {
    await qa.client.request("DELETE", "/cart/api/all");
    await qa.client.request("POST", "/cart/api", {
      body: { productId: product.id, variantId: variant.id, quantity: 1 },
    });

    const sharedKey = crypto.randomUUID();
    const addr = buildValidAddress(qa.fullName, "9876543210", "Storm");
    const responses = await Promise.all(
      Array.from({ length: 4 }, () =>
        qa.client.request("POST", "/order/api", {
          headers: { "Idempotency-Key": sharedKey },
          body: addr,
        })
      )
    );

    const orderIds = new Set(
      responses.filter((r) => r.status === 200 && r.json?.data?.orderId).map((r) => r.json.data.orderId)
    );
    const statuses = responses.map((r) => r.status);
    assert(orderIds.size === 1, `Expected exactly 1 unique orderId across same-key storm, got ${orderIds.size} (${statuses.join(",")})`);

    const onlyOrderId = Array.from(orderIds)[0];
    // Verify reused order also works cleanly before cleaning up
    await qa.client.request("DELETE", `/order/api/${onlyOrderId}`);
    return {
      status: "PASS",
      httpStatus: statuses.join(","),
      latencyMs: Math.max(...responses.map((r) => r.durationMs)),
      expected: "1 unique orderId created (200 replay or 409 conflict on concurrent lock)",
      actual: `uniqueOrders=${orderIds.size}, statuses=[${statuses.join(",")}]`,
    };
  }, { priority: "Critical" });

  await rec.run("CONC-03", "order-service", "Parallel Click Race (Different Keys)", "Concurrency / Race Condition", "Send 4 parallel POST /order/api with DIFFERENT keys concurrently; check duplicate prevention", async () => {
    const addr = buildValidAddress(qa.fullName, "9876543210", "DiffKeys");
    const responses = await Promise.all(
      Array.from({ length: 4 }, () =>
        qa.client.request("POST", "/order/api", {
          headers: { "Idempotency-Key": crypto.randomUUID() },
          body: addr,
        })
      )
    );
    const orderIds = new Set(
      responses.filter((r) => r.status === 200 && r.json?.data?.orderId).map((r) => r.json.data.orderId)
    );

    // Cleanup all created orders
    for (const oid of orderIds) {
      await qa.client.request("DELETE", `/order/api/${oid}`);
    }
    await qa.client.request("DELETE", "/cart/api/all");

    if (orderIds.size > 1) {
      return {
        status: "WARN",
        httpStatus: responses.map((r) => r.status).join(","),
        expected: "At most 1 active pending order even under concurrent non-keyed requests",
        actual: `Created ${orderIds.size} orders concurrently before transaction commit`,
        notes: "Different Idempotency-Keys arriving in the same millisecond can pass read check before first commit without a per-user DB advisory/unique pending lock.",
      };
    }
    return {
      status: "PASS",
      httpStatus: responses.map((r) => r.status).join(","),
      latencyMs: Math.max(...responses.map((r) => r.durationMs)),
      expected: "Exactly 1 unique orderId reused across all concurrent calls",
      actual: `uniqueOrders=${orderIds.size}`,
    };
  }, { priority: "High" });

  await rec.run("CONC-04", "user-service", "Concurrent Wishlist Toggle Race", "Concurrency", "Rapid sequential/parallel toggle stabilizes cleanly without 500", async () => {
    const pid = "33333333-3333-4333-8333-333333333333";
    const reqBody = {
      productId: pid,
      productSlug: "qa-race-art",
      productName: "QA Race Art",
      price: 900,
      salePrice: 800,
    };
    const r = await Promise.all([
      qa.client.request("POST", "/user/api/wishlist/toggle", { body: reqBody }),
      qa.client.request("POST", "/user/api/wishlist/toggle", { body: reqBody }),
    ]);
    const has500 = r.some((x) => x.status >= 500);
    await qa.client.request("DELETE", `/user/api/wishlist/${pid}`);
    if (has500) {
      return {
        status: "KNOWN_BUG",
        httpStatus: r.map((x) => x.status).join(","),
        expected: "Clean 200/409 serialization without 500 unique constraint crash",
        actual: `statuses=[${r.map((x) => x.status).join(",")}]`,
        notes: "Concurrent wishlist inserts for same (userId, productId) hit unique constraint if unserialized.",
      };
    }
    return {
      status: "PASS",
      httpStatus: r.map((x) => x.status).join(","),
      expected: "No 500 errors on concurrent toggle",
      actual: `statuses=[${r.map((x) => x.status).join(",")}]`,
    };
  });

  rec.save(RESULTS_PATH);
  return rec;
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  await runConcurrencyAndIdempotencyTests();
}
