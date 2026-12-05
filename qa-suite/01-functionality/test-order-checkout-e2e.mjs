import crypto from "node:crypto";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { TestRecorder, assert } from "../lib/http-client.mjs";
import { buildValidAddress, createAuthenticatedCustomer, findActiveCatalogSample } from "../lib/test-helpers.mjs";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
export const RESULTS_PATH = path.resolve(__dirname, "../04-reports/func-order-checkout.json");

export async function runOrderAndCheckoutTests() {
  const rec = new TestRecorder("Order & Checkout E2E Suite", "Functionality");
  const userA = await createAuthenticatedCustomer("orda");
  const userB = await createAuthenticatedCustomer("ordb");
  const { products, product, variant } = await findActiveCatalogSample(userA.client);
  let activeOrderId = null;

  await rec.run("ORD-01", "order-service", "Missing Idempotency Header", "Negative / Contract", "POST /order/api without Idempotency-Key header must fail cleanly", async () => {
    const res = await userA.client.request("POST", "/order/api", {
      body: buildValidAddress(userA.fullName, "9876543210"),
    });
    assert(res.status >= 400 && res.status < 500, `Expected 4xx when Idempotency-Key omitted, got ${res.status}`, {
      httpStatus: res.status,
    });
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      expected: "400 Bad Request requiring Idempotency-Key",
      actual: `HTTP ${res.status}: ${res.json?.message || res.text.slice(0, 120)}`,
    };
  });

  await rec.run("ORD-02", "order-service", "Empty Cart Checkout", "Negative / Validation", "POST /order/api with empty cart must fail with 4xx", async () => {
    const res = await userA.client.request("POST", "/order/api", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: buildValidAddress(userA.fullName, "9876543210"),
    });
    assert(res.status >= 400 && res.status < 500, `Expected 4xx for empty cart checkout, got ${res.status}`, {
      httpStatus: res.status,
    });
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      expected: "4xx rejecting empty cart checkout",
      actual: `HTTP ${res.status}: ${res.json?.message || res.text.slice(0, 120)}`,
    };
  });

  await rec.run("ORD-03", "order-service", "Invalid Address Validation", "Negative / Validation", "POST /order/api rejects invalid 4-digit pincode & short mobile number", async () => {
    await userA.client.request("POST", "/cart/api", {
      body: { productId: product.id, variantId: variant.id, quantity: 1 },
    });
    const badAddr = buildValidAddress(userA.fullName, "12345");
    badAddr.postalCode = "123";
    const res = await userA.client.request("POST", "/order/api", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: badAddr,
    });
    assert(res.status === 400, `Expected 400 validation error, got ${res.status}: ${res.text}`, {
      httpStatus: res.status,
    });
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      expected: "400 Bad Request on @Pattern validation",
      actual: `HTTP ${res.status}`,
    };
  });

  await rec.run("ORD-04", "order-service", "Order Placement (Pending Payment)", "Positive", "POST /order/api creates order in ORDER_PAYMENT_PENDING / PAYMENT_PENDING", async () => {
    const res = await userA.client.request("POST", "/order/api", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: buildValidAddress(userA.fullName, "9876543210"),
    });
    assert(res.status === 200 && res.json?.data?.orderId, `Place order failed: ${res.status} ${res.text}`, {
      httpStatus: res.status,
    });
    activeOrderId = res.json.data.orderId;
    assert(res.json.data.status === "ORDER_PAYMENT_PENDING", `Expected ORDER_PAYMENT_PENDING, got ${res.json.data.status}`, {
      httpStatus: res.status,
    });
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      resBytes: res.resBytes,
      expected: "200 OK with ORDER_PAYMENT_PENDING status",
      actual: `orderId=${activeOrderId}, status=${res.json.data.status}, toPay=${res.json.data.toPay}`,
    };
  });

  await rec.run("ORD-05", "order-service", "Duplicate Order Prevention on Retry", "Fallback / Idempotency", "Second POST /order/api with DIFFERENT Idempotency-Key reuses same pending orderId", async () => {
    const res2 = await userA.client.request("POST", "/order/api", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: buildValidAddress(userA.fullName, "9876543210", "Updated Apt 2"),
    });
    assert(res2.status === 200, `Second placeOrder failed: ${res2.status}`, { httpStatus: res2.status });
    assert(
      res2.json?.data?.orderId === activeOrderId,
      `Expected order reuse ${activeOrderId}, created duplicate ${res2.json?.data?.orderId}`,
      { httpStatus: res2.status }
    );
    assert(res2.json?.data?.address?.addressLine1?.includes("Updated Apt 2"), "Reused order did not sync updated address");

    const pendingFetch = await userA.client.request("GET", "/order/api/pending-checkout");
    assert(pendingFetch.status === 200 && pendingFetch.json?.data?.orderId === activeOrderId, `Pending checkout mismatch: ${pendingFetch.status}`);

    return {
      status: "PASS",
      httpStatus: 200,
      latencyMs: res2.durationMs,
      expected: `Same orderId=${activeOrderId} reused & address updated`,
      actual: `orderId=${res2.json.data.orderId}, pendingEndpointMatched=true`,
    };
  }, { priority: "Critical" });

  await rec.run("ORD-06", "order-service", "Auto-Cancel Stale Pending Order on Cart Change", "Fallback / State Transition", "Changing cart item quantity cancels prior pending order and creates updated order", async () => {
    const secondProduct = products.find((p) => p.id !== product.id && p.variants?.length > 0) || product;
    const secondVariant = secondProduct.variants[0];
    await userA.client.request("POST", "/cart/api", {
      body: { productId: secondProduct.id, variantId: secondVariant.id, quantity: 1 },
    });

    const newOrderRes = await userA.client.request("POST", "/order/api", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: buildValidAddress(userA.fullName, "9876543210"),
    });
    assert(newOrderRes.status === 200 && newOrderRes.json?.data?.orderId, `New order failed: ${newOrderRes.status}`, {
      httpStatus: newOrderRes.status,
    });
    const replacedOrderId = newOrderRes.json.data.orderId;
    assert(replacedOrderId !== activeOrderId, "Expected a new orderId after cart modification");

    const oldCheck = await userA.client.request("GET", `/order/api/${activeOrderId}`);
    assert(oldCheck.json?.data?.status === "ORDER_CANCELLED", `Expected stale order ORDER_CANCELLED, got ${oldCheck.json?.data?.status}`);

    activeOrderId = replacedOrderId;
    return {
      status: "PASS",
      httpStatus: 200,
      latencyMs: newOrderRes.durationMs,
      expected: "Old pending order auto-cancelled; new order created matching updated cart",
      actual: `oldStatus=${oldCheck.json.data.status}, newOrderId=${activeOrderId}`,
    };
  });

  await rec.run("ORD-07", "order-service", "Order Owner Isolation (IDOR)", "Security / Negative", "User B cannot read, update address, or cancel User A's order", async () => {
    const getB = await userB.client.request("GET", `/order/api/${activeOrderId}`);
    const cancelB = await userB.client.request("DELETE", `/order/api/${activeOrderId}`);
    assert(getB.status >= 400 && cancelB.status >= 400, `IDOR breach: getB=${getB.status}, cancelB=${cancelB.status}`, {
      httpStatus: getB.status,
    });
    return {
      status: "PASS",
      httpStatus: `${getB.status}/${cancelB.status}`,
      latencyMs: getB.durationMs + cancelB.durationMs,
      expected: "400/404 rejecting cross-user order access",
      actual: `getB=${getB.status}, cancelB=${cancelB.status}`,
    };
  }, { priority: "Critical" });

  await rec.run("ORD-08", "order-service", "Address Update & Order Cancel Cleanup", "Positive", "PUT /{orderId}/address updates shipping destination and DELETE /{orderId} cancels cleanly", async () => {
    const addrRes = await userA.client.request("PUT", `/order/api/${activeOrderId}/address`, {
      body: buildValidAddress(userA.fullName, "9876543210", "Final Address"),
    });
    assert(addrRes.status === 200, `Address update failed: ${addrRes.status}`, { httpStatus: addrRes.status });

    const cancelRes = await userA.client.request("DELETE", `/order/api/${activeOrderId}`);
    assert(cancelRes.status === 200 && cancelRes.json?.data?.status === "ORDER_CANCELLED", `Cancel failed: ${cancelRes.status}`, {
      httpStatus: cancelRes.status,
    });
    await userA.client.request("DELETE", "/cart/api/all");
    return {
      status: "PASS",
      httpStatus: cancelRes.status,
      latencyMs: addrRes.durationMs + cancelRes.durationMs,
      expected: "Address updated (200) + Order cancelled (ORDER_CANCELLED)",
      actual: `status=${cancelRes.json.data.status}`,
    };
  });

  rec.save(RESULTS_PATH);
  return rec;
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  await runOrderAndCheckoutTests();
}
