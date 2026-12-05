import crypto from "node:crypto";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { CookieSession, TestRecorder, assert } from "../lib/http-client.mjs";
import { buildValidAddress, createAuthenticatedCustomer, findActiveCatalogSample } from "../lib/test-helpers.mjs";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
export const RESULTS_PATH = path.resolve(__dirname, "../04-reports/func-payment-webhooks.json");

export async function runPaymentAndWebhookTests() {
  const rec = new TestRecorder("Payment & Webhook Security Suite", "Functionality");
  const anon = new CookieSession("webhook-attacker");
  const userA = await createAuthenticatedCustomer("paya");
  const userB = await createAuthenticatedCustomer("payb");
  const { product, variant } = await findActiveCatalogSample(userA.client);

  // Create a pending order for User A
  await userA.client.request("POST", "/cart/api", {
    body: { productId: product.id, variantId: variant.id, quantity: 1 },
  });
  const orderRes = await userA.client.request("POST", "/order/api", {
    headers: { "Idempotency-Key": crypto.randomUUID() },
    body: buildValidAddress(userA.fullName, "9876543210"),
  });
  const orderId = orderRes.json?.data?.orderId;

  await rec.run("PAY-01", "payment-service", "Webhook Missing Signature", "Security / Negative", "POST /payment/api/webhook without signature headers must reject request", async () => {
    const res = await anon.request("POST", "/payment/api/webhook", {
      body: { event: "order.paid", payload: {} },
    });
    assert(res.status >= 400, `Expected webhook without signature to be rejected, got ${res.status}`, { httpStatus: res.status });
    return {
      status: res.status === 500 ? "WARN" : "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      expected: "400/401/403 rejection (note: uncaught SecurityException returns 500 cleanly or 4xx)",
      actual: `HTTP ${res.status}`,
      notes: res.status === 500 ? "SecurityException is not mapped to 401/403 in GlobalExceptionHandler (returns 500)." : "",
    };
  });

  await rec.run("PAY-02", "payment-service", "Forged Razorpay Webhook Signature", "Security / Negative", "POST /payment/api/webhook with fake X-Razorpay-Signature is rejected", async () => {
    const res = await anon.request("POST", "/payment/api/webhook", {
      headers: { "X-Razorpay-Signature": "deadbeef1234567890" },
      body: { event: "payment.captured", payload: { payment: { entity: { order_id: "order_fake", id: "pay_fake" } } } },
    });
    assert(res.status >= 400 && res.status < 500, `Expected 4xx forged webhook rejection, got ${res.status}: ${res.text}`, {
      httpStatus: res.status,
    });
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      expected: "400 Invalid webhook signature",
      actual: `HTTP ${res.status}: ${res.json?.message || res.text.slice(0, 100)}`,
    };
  }, { priority: "Critical" });

  await rec.run("PAY-03", "payment-service", "Forged UPI Gateway Webhook Signature", "Security / Negative", "POST /payment/api/webhook with fake X-Signature fails HMAC check", async () => {
    const res = await anon.request("POST", "/payment/api/webhook", {
      headers: {
        "X-Signature": "t=9999999999,v1=00000000000000000000000000000000",
        "X-Event-Id": "evt_fake",
        "X-Event": "order.paid",
      },
      body: {
        event_id: "evt_fake",
        event: "order.paid",
        data: { environment: "sandbox", order_id: "upi_fake", status: "paid", amount: "260.00", currency: "INR" },
      },
    });
    assert(res.status >= 400, `Expected forged UPI webhook rejection, got ${res.status}`, { httpStatus: res.status });
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      expected: "400 HMAC / timestamp validation failure",
      actual: `HTTP ${res.status}`,
    };
  }, { priority: "Critical" });

  await rec.run("PAY-04", "payment-service", "Verify Payment Forged Signature", "Negative / Validation", "POST /payment/api/verify rejects bogus Razorpay signature or missing payment", async () => {
    const res = await userA.client.request("POST", "/payment/api/verify", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: {
        paymentId: "22222222-2222-4222-8222-222222222222",
        providerOrderId: "order_fake",
        providerPaymentId: "pay_fake",
        providerSignature: "bad_sig",
      },
    });
    assert(res.status >= 400 && res.status < 500, `Expected 4xx rejection on fake verify, got ${res.status}`, { httpStatus: res.status });
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      expected: "400/404 rejecting non-existent/invalid payment verification",
      actual: `HTTP ${res.status}`,
    };
  });

  await rec.run("PAY-05", "payment-service", "COD Checkout End-to-End", "Positive", "POST /payment/api/cod confirms order (ORDER_CONFIRMED / COD_PENDING) and clears cart", async () => {
    assert(orderId, "No orderId prepared for COD test");
    const codRes = await userA.client.request("POST", "/payment/api/cod", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: { orderId },
    });
    assert(codRes.status === 200 && codRes.json?.data?.gateway === "COD", `COD confirmation failed: ${codRes.status} ${codRes.text}`, {
      httpStatus: codRes.status,
    });
    assert(codRes.json?.data?.status === "COD_CONFIRMED", `Expected COD_CONFIRMED, got ${codRes.json?.data?.status}`);

    const orderAfter = await userA.client.request("GET", `/order/api/${orderId}`);
    assert(orderAfter.json?.data?.status === "ORDER_CONFIRMED", `Order status mismatch after COD: ${orderAfter.json?.data?.status}`);
    assert(orderAfter.json?.data?.paymentStatus === "COD_PENDING", `Order paymentStatus mismatch: ${orderAfter.json?.data?.paymentStatus}`);

    // Cross-user read check
    const crossRead = await userB.client.request("GET", `/payment/api/order/${orderId}`);
    assert(crossRead.status >= 400, `IDOR on GET /payment/api/order/{orderId}: User B got ${crossRead.status}`);

    // Cleanup: cancel COD QA order so inventory reservation is released
    await userA.client.request("DELETE", `/order/api/${orderId}`);
    return {
      status: "PASS",
      httpStatus: codRes.status,
      latencyMs: codRes.durationMs,
      expected: "COD_CONFIRMED, Order=ORDER_CONFIRMED/COD_PENDING, cross-user read blocked",
      actual: `COD=${codRes.json.data.status}, Order=${orderAfter.json.data.status}/${orderAfter.json.data.paymentStatus}, userB=${crossRead.status}`,
    };
  }, { priority: "Critical" });

  await rec.run("PAY-06", "payment-service", "Dead UpiWebhookController Exposure Check", "Fallback / Audit", "Check /api/webhooks/upi direct/gateway exposure status", async () => {
    const res = await anon.request("POST", "/api/webhooks/upi", { body: { event: "order.paid", data: {} } });
    return {
      status: res.status === 404 || res.status === 401 || res.status === 403 ? "PASS" : "WARN",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      expected: "Not exposed via gateway (404/401/403)",
      actual: `HTTP ${res.status}`,
      notes: "Note: UpiWebhookController (/api/webhooks/upi) exists as dead TODO code inside payment-service jar though blocked at gateway.",
    };
  });

  rec.save(RESULTS_PATH);
  return rec;
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  await runPaymentAndWebhookTests();
}
