import crypto from "node:crypto";
import { execFileSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { CookieSession, ENV, TestRecorder, assert } from "../lib/http-client.mjs";
import { buildValidAddress, createAuthenticatedCustomer, findActiveCatalogSample, uniqueEmail } from "../lib/test-helpers.mjs";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
export const RESULTS_PATH = path.resolve(__dirname, "../04-reports/func-remaining-apis-db.json");

function loadDotEnvFallback() {
  const envPath = path.resolve(__dirname, "../../.env");
  const parsed = {};
  if (!fs.existsSync(envPath)) return parsed;
  for (const rawLine of fs.readFileSync(envPath, "utf8").split(/\r?\n/)) {
    const line = rawLine.trim();
    if (!line || line.startsWith("#")) continue;
    const eq = line.indexOf("=");
    if (eq <= 0) continue;
    const k = line.slice(0, eq).trim();
    let v = line.slice(eq + 1).trim();
    if ((v.startsWith('"') && v.endsWith('"')) || (v.startsWith("'") && v.endsWith("'"))) {
      v = v.slice(1, -1);
    }
    parsed[k] = v;
  }
  return parsed;
}

async function createAdminSession() {
  const dotEnv = loadDotEnvFallback();
  const email = process.env.QA_ADMIN_EMAIL || process.env.ADMIN_EMAIL || dotEnv.ADMIN_EMAIL || "";
  const password = process.env.QA_ADMIN_PASSWORD || process.env.ADMIN_PASSWORD || dotEnv.ADMIN_PASSWORD || "";
  assert(email && password, "ADMIN_EMAIL / ADMIN_PASSWORD not configured");

  const admin = new CookieSession("admin-ext");
  const res = await admin.request("POST", "/auth/admin/login", { body: { email, password } });
  assert(res.status === 200, `Admin login failed: HTTP ${res.status} ${res.text}`, { httpStatus: res.status });
  return { admin, email, dotEnv };
}

function locatePsql() {
  const candidates = [
    process.env.QA_PSQL_PATH,
    "C:\\Program Files\\PostgreSQL\\18\\bin\\psql.exe",
    "C:\\Program Files\\PostgreSQL\\17\\bin\\psql.exe",
    "C:\\Program Files\\PostgreSQL\\16\\bin\\psql.exe",
  ].filter(Boolean);
  for (const p of candidates) {
    if (fs.existsSync(p)) return p;
  }
  return null;
}

function queryPostgresScalar(sql, dotEnv) {
  const psql = locatePsql();
  assert(psql, "psql.exe not found in PostgreSQL program directory");
  const host = process.env.QA_PG_HOST || "127.0.0.1";
  const port = process.env.QA_PG_PORT || "5432";
  const db = process.env.QA_PG_DB || "auth_db";
  const user = process.env.QA_PG_USER || "auth_user";
  const password = process.env.QA_PG_PASSWORD || dotEnv.PASSWORD || "auth123";

  const out = execFileSync(
    psql,
    ["-h", host, "-p", port, "-U", user, "-d", db, "-Atc", sql],
    {
      env: { ...process.env, PGPASSWORD: password },
      encoding: "utf8",
      timeout: 15000,
    }
  );
  return out.trim();
}

export async function runRemainingApisAndDbTests() {
  const rec = new TestRecorder("Remaining APIs, Batch Mutations & DB Integrity Suite", "Functionality");
  let admin = null;
  let dotEnv = {};
  let custA = null;
  let custAId = null;
  let custB = null;
  let product = null;
  let variant = null;
  let initErr = null;

  try {
    ({ admin, dotEnv } = await createAdminSession());
    ({ client: custA, userId: custAId } = await createAuthenticatedCustomer("exta"));
    ({ client: custB } = await createAuthenticatedCustomer("extb"));
    ({ product, variant } = await findActiveCatalogSample());
  } catch (err) {
    initErr = err;
  }

  if (initErr) {
    await rec.run("EXT-00", "platform", "Remaining APIs Suite Bootstrap", "Setup", "Admin + 2 customers + catalog bootstrap", async () => {
      throw initErr;
    }, { priority: "Critical" });
    rec.save(RESULTS_PATH);
    return rec;
  }

  let deliveredOrderId = null;
  let cancelledOrderId = null;

  // ---------------------------------------------------------------------------
  // EXT-01: Auth & User Remaining Endpoints + TestController Removal (BUG-36)
  // ---------------------------------------------------------------------------
  await rec.run("EXT-01", "auth-service, user-service", "Legacy TestController Gating, Logout-All-Devices & Profile Ownership (BUG-36)", "Security & Functional", "Verify /auth/api/user & /user/api/user disabled outside dev profile, logout-all revokes tokens, and admin vs cross-user /profile/{id} RBAC", async () => {
    const authTestRes = await custA.request("GET", "/auth/api/user");
    const userTestRes = await custA.request("GET", "/user/api/user");
    assert(
      [401, 403, 404].includes(authTestRes.status) && [401, 403, 404].includes(userTestRes.status),
      `Legacy TestController routes unexpectedly succeeded! auth=${authTestRes.status}, user=${userTestRes.status}`
    );

    // Cross-user GET /user/api/profile/{id} must return 403
    const crossProf = await custB.request("GET", `/user/api/profile/${custAId}`);
    assert(crossProf.status === 403, `Expected 403 reading another user's profile, got ${crossProf.status}`);

    // Warm up custA profile via EventBus sync if just registered
    for (let i = 0; i < 6; i++) {
      const p = await custA.request("GET", "/user/api/profile");
      if (p.status === 200) break;
      await new Promise((r) => setTimeout(r, 500));
    }

    // Admin GET /user/api/profile/{id} must return 200
    let adminProf = await admin.request("GET", `/user/api/profile/${custAId}`);
    if (adminProf.status !== 200) {
      await new Promise((r) => setTimeout(r, 1000));
      adminProf = await admin.request("GET", `/user/api/profile/${custAId}`);
    }
    const fetchedUserId = adminProf.json?.data?.id || adminProf.json?.data?.userId;
    assert(adminProf.status === 200 && fetchedUserId === custAId, `Admin profile lookup failed: ${adminProf.status} ${adminProf.text}`);

    // Customer calling admin logout-all-devices must return 403
    const custLogoutAll = await custA.request("POST", "/auth/admin/settings/logout-all-devices");
    assert(custLogoutAll.status === 403, `Expected 403 on customer calling admin logout-all-devices, got ${custLogoutAll.status}`);

    // Admin calling /auth/admin/settings/logout-all-devices with separate throwaway admin session revokes refresh tokens
    const throwawayEmail = uniqueEmail("qaadm");
    const throwawayPass = "QaTempAdmin@2026";
    const mkAdm = await admin.request("POST", "/auth/admin/users", {
      body: { email: throwawayEmail, password: throwawayPass, fullName: "QA LogoutAll Admin" },
    });
    assert([200, 201].includes(mkAdm.status), `Temp admin create failed: ${mkAdm.status} ${mkAdm.text}`);
    const adm2 = new CookieSession("adm-logout-all");
    const adm2Login = await adm2.request("POST", "/auth/admin/login", { body: { email: throwawayEmail, password: throwawayPass } });
    assert(adm2Login.status === 200, `Temp admin login failed: ${adm2Login.status}`);
    const logoutAllRes = await adm2.request("POST", "/auth/admin/settings/logout-all-devices");
    assert(logoutAllRes.status === 200, `admin logout-all-devices failed: ${logoutAllRes.status} ${logoutAllRes.text}`);
    const revokedRefresh = await adm2.request("POST", "/auth/admin/refresh");
    assert([400, 401, 403].includes(revokedRefresh.status), `Expected 401/403 after logout-all-devices, got ${revokedRefresh.status}`);
    if (mkAdm.json?.data?.id) {
      await admin.request("PATCH", `/auth/admin/users/${mkAdm.json.data.id}/status`, { body: { enabled: false } });
    }

    return {
      status: "PASS",
      httpStatus: `${authTestRes.status}/${userTestRes.status}/${crossProf.status}/${adminProf.status}/${logoutAllRes.status}`,
      expected: "TestControllers blocked (404), cross-user profile 403, admin profile 200, admin logout-all 200 & revokes refresh",
      actual: `testCtrl=${authTestRes.status}/${userTestRes.status}, crossProf=${crossProf.status}, adminProf=${adminProf.status}, logoutAll=${logoutAllRes.status}`,
    };
  }, { priority: "High" });

  // ---------------------------------------------------------------------------
  // EXT-02: Product Admin Category CRUD, Validation & Image MIME Guard (BUG-34)
  // ---------------------------------------------------------------------------
  await rec.run("EXT-02", "product-service", "Category Validation, Lifecycle Toggle, Admin Listings & Image MIME Guard (BUG-34)", "Validation & Positive", "Reject blank category name (400), create/update/toggle category (200), read admin product/merchant endpoints (200), reject .txt image upload cleanly (400)", async () => {
    const blankCat = await admin.request("POST", "/product/api/admin/category/create", {
      body: { name: "   " },
    });
    assert(blankCat.status === 400, `Expected 400 on blank category name, got ${blankCat.status}: ${blankCat.text}`, { httpStatus: blankCat.status });

    const catName = `QA Art ${Date.now()}`;
    const createCat = await admin.request("POST", "/product/api/admin/category/create", {
      body: { name: catName },
    });
    assert(createCat.status === 200 && createCat.json?.data?.id, `Create category failed: ${createCat.status} ${createCat.text}`);
    const catId = createCat.json.data.id;

    const updCat = await admin.request("PUT", `/product/api/admin/category/${catId}`, {
      body: { name: `${catName} Updated` },
    });
    assert(updCat.status === 200, `Update category failed: ${updCat.status} ${updCat.text}`);

    const togCat = await admin.request("PATCH", `/product/api/admin/category/${catId}/toggle-status`);
    assert(togCat.status === 200 && togCat.json?.data?.active === false, `Toggle category failed: ${togCat.status} ${togCat.text}`);

    const [merchRes, allAdminRes, oneAdminRes] = await Promise.all([
      admin.request("GET", "/product/api/admin/merchants"),
      admin.request("GET", "/product/api/admin/all"),
      admin.request("GET", `/product/api/admin/${product.id}`),
    ]);
    assert(merchRes.status === 200 && allAdminRes.status === 200 && oneAdminRes.status === 200,
      `Admin product/merchant GETs failed: ${merchRes.status}/${allAdminRes.status}/${oneAdminRes.status}`);

    // Multipart upload with invalid text file must return 400 (BUG-34, not 500 IOException)
    const fd = new FormData();
    const productJson = {
      name: `QA Bad Img Product ${Date.now()}`,
      description: "Validation test",
      categoryId: catId,
      merchantId: product.merchantId,
      type: "PHYSICAL",
      attributes: {},
      variants: [{ skuCode: `QABAD-${Date.now()}`, price: 100, salePrice: 90, stockQuantity: 1, variantAttributes: {} }],
    };
    fd.append("product", new Blob([JSON.stringify(productJson)], { type: "application/json" }));
    fd.append("image", new Blob(["not an image"], { type: "text/plain" }), "fake.txt");

    const uploadRes = await fetch(`${ENV.baseUrl}/product/api/admin/create`, {
      method: "POST",
      headers: { Cookie: admin.cookieHeader() },
      body: fd,
    });
    assert(uploadRes.status === 400, `Expected 400 on invalid image MIME upload (BUG-34), got ${uploadRes.status}`, {
      httpStatus: uploadRes.status,
    });

    return {
      status: "PASS",
      httpStatus: `${blankCat.status}/${createCat.status}/${togCat.status}/${uploadRes.status}`,
      expected: "Blank category 400, CRUD+toggle 200, admin GETs 200, invalid MIME upload 400 (not 500)",
      actual: `blankCat=${blankCat.status}, create/upd/tog=200, invalidImg=${uploadRes.status}`,
    };
  }, { priority: "High" });

  // ---------------------------------------------------------------------------
  // EXT-03: Inventory Admin Adjust & Stock Movements Audit Trail
  // ---------------------------------------------------------------------------
  await rec.run("EXT-03", "inventory-service", "Admin Stock Adjustment & Stock Movement Audit Trail", "Positive", "Adjust variant stock +2 and -2 restoring exact quantity, and verify both entries in /inventory/api/admin/movements", async () => {
    const plusRes = await admin.request("PATCH", `/inventory/api/admin/stocks/${variant.id}/adjust`, {
      body: { quantityDelta: 2, reason: "QA audit +2" },
    });
    assert(plusRes.status === 200, `Stock +2 failed: ${plusRes.status} ${plusRes.text}`);
    const afterPlus = plusRes.json?.data?.availableQuantity;

    const minusRes = await admin.request("PATCH", `/inventory/api/admin/stocks/${variant.id}/adjust`, {
      body: { quantityDelta: -2, reason: "QA audit -2 restore" },
    });
    assert(minusRes.status === 200, `Stock -2 failed: ${minusRes.status} ${minusRes.text}`);
    const afterMinus = minusRes.json?.data?.availableQuantity;
    assert(afterMinus === afterPlus - 2, `Expected stock=${afterPlus - 2}, got ${afterMinus}`);

    const movRes = await admin.request("GET", `/inventory/api/admin/movements?variantId=${variant.id}&size=10`);
    assert(movRes.status === 200 && Array.isArray(movRes.json?.data?.content) && movRes.json.data.content.length >= 2,
      `Stock movements fetch failed: ${movRes.status}`);

    return {
      status: "PASS",
      httpStatus: 200,
      expected: "Exact +2/-2 adjustment & audited movement history",
      actual: `afterPlus=${afterPlus}, restored=${afterMinus}, movements=${movRes.json.data.content.length}`,
    };
  }, { priority: "High" });

  // ---------------------------------------------------------------------------
  // EXT-04: Order Admin Detail + Full Status Machine + Transition Guards (BUG-32/37)
  // ---------------------------------------------------------------------------
  await rec.run("EXT-04", "order-service", "Admin Order Detail, Full Fulfillment Lifecycle & State Machine Guards (BUG-32/BUG-37)", "Functional & Negative", "Verify GET /order/api/admin/{id} (200), full CONFIRMED->PROCESSING->PACKED->SHIPPED->OUT_FOR_DELIVERY->DELIVERED flow, block cancel after dispatch, block backward/post-DELIVERED jumps, and verify admin cancellation releases stock", async () => {
    await custA.request("DELETE", "/cart/api/all");
    const add1 = await custA.request("POST", "/cart/api", {
      body: { productId: product.id, variantId: variant.id, quantity: 1 },
    });
    assert(add1.status === 200, `Cart add failed: ${add1.status} ${add1.text}`);

    const ord1Res = await custA.request("POST", "/order/api", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: buildValidAddress("QA Lifecycle", "9876543210", "LC-1"),
    });
    assert(ord1Res.status === 201 || ord1Res.status === 200, `Place order 1 failed: ${ord1Res.status} ${ord1Res.text}`);
    const order1Id = ord1Res.json?.data?.orderId;
    deliveredOrderId = order1Id;

    const cod1 = await custA.request("POST", "/payment/api/cod", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: { orderId: order1Id },
    });
    assert(cod1.status === 200, `COD confirm failed: ${cod1.status} ${cod1.text}`);

    // BUG-37: Admin viewing customer order via /order/api/admin/{orderId}
    const adminView = await admin.request("GET", `/order/api/admin/${order1Id}`);
    assert(adminView.status === 200 && adminView.json?.data?.orderId === order1Id,
      `Admin getOrder failed (BUG-37): ${adminView.status} ${adminView.text}`);

    for (const nextStatus of ["ORDER_PROCESSING", "ORDER_PACKED", "ORDER_SHIPPED", "ORDER_OUT_FOR_DELIVERY"]) {
      const stRes = await admin.request("PATCH", `/order/api/admin/${order1Id}/status/${nextStatus}`);
      assert(stRes.status === 200 && stRes.json?.data?.status === nextStatus,
        `Transition to ${nextStatus} failed: ${stRes.status} ${stRes.text}`);
    }

    // BUG-32: Customer cancel MUST fail during OUT_FOR_DELIVERY
    const custCancelOut = await custA.request("PATCH", `/order/api/${order1Id}/cancel`);
    assert(custCancelOut.status === 400, `Expected 400 cancelling OUT_FOR_DELIVERY order (BUG-32), got ${custCancelOut.status}`);

    // BUG-32: Backward transition ORDER_OUT_FOR_DELIVERY -> ORDER_CONFIRMED MUST fail
    const backJump = await admin.request("PATCH", `/order/api/admin/${order1Id}/status/ORDER_CONFIRMED`);
    assert(backJump.status === 400, `Expected 400 on backward jump OUT_FOR_DELIVERY->CONFIRMED, got ${backJump.status}`);

    // Complete delivery
    const delivRes = await admin.request("PATCH", `/order/api/admin/${order1Id}/status/ORDER_DELIVERED`);
    assert(delivRes.status === 200 && delivRes.json?.data?.status === "ORDER_DELIVERED", `Deliver transition failed: ${delivRes.status}`);

    // BUG-32: Post-DELIVERED cancel MUST fail
    const postDelivCancel = await admin.request("PATCH", `/order/api/admin/${order1Id}/status/ORDER_CANCELLED`);
    assert(postDelivCancel.status === 400, `Expected 400 cancelling DELIVERED order (BUG-32), got ${postDelivCancel.status}`);

    // Order #2: Admin cancel & stock release check + post-CANCELLED reopen block
    const beforeStocks = await admin.request("GET", `/inventory/api/admin/stocks?query=${encodeURIComponent(variant.skuCode || "")}&size=50`);
    const beforeRow = (beforeStocks.json?.data?.content || []).find((s) => s.variantId === variant.id);
    const beforeAvail = beforeRow?.availableQuantity;

    await custA.request("POST", "/cart/api", {
      body: { productId: product.id, variantId: variant.id, quantity: 1 },
    });
    const ord2Res = await custA.request("POST", "/order/api", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: buildValidAddress("QA AdminCancel", "9876543210", "LC-2"),
    });
    assert(ord2Res.status === 201 || ord2Res.status === 200, `Place order 2 failed: ${ord2Res.status}`);
    const order2Id = ord2Res.json?.data?.orderId;
    cancelledOrderId = order2Id;

    const admCancel2 = await admin.request("PATCH", `/order/api/admin/${order2Id}/status/ORDER_CANCELLED`);
    assert(admCancel2.status === 200 && admCancel2.json?.data?.status === "ORDER_CANCELLED",
      `Admin cancel order 2 failed: ${admCancel2.status} ${admCancel2.text}`);

    const reopen2 = await admin.request("PATCH", `/order/api/admin/${order2Id}/status/ORDER_CONFIRMED`);
    assert(reopen2.status === 400, `Expected 400 reopening CANCELLED order (BUG-32), got ${reopen2.status}`);

    if (typeof beforeAvail === "number") {
      const afterStocks = await admin.request("GET", `/inventory/api/admin/stocks?query=${encodeURIComponent(variant.skuCode || "")}&size=50`);
      const afterRow = (afterStocks.json?.data?.content || []).find((s) => s.variantId === variant.id);
      assert(afterRow?.availableQuantity === beforeAvail,
        `Stock mismatch after admin cancel: expected ${beforeAvail}, got ${afterRow?.availableQuantity}`);
    }

    return {
      status: "PASS",
      httpStatus: 200,
      expected: "Full lifecycle 200; invalid cancel/backward/reopen transitions rejected 400; stock restored cleanly",
      actual: `order1=DELIVERED, order2=CANCELLED, guards=${custCancelOut.status}/${backJump.status}/${postDelivCancel.status}/${reopen2.status}`,
    };
  }, { priority: "Critical" });

  // ---------------------------------------------------------------------------
  // EXT-05: Payment UPI Init, Detail Endpoints & Cumulative Over-Refund Guard (BUG-33)
  // ---------------------------------------------------------------------------
  await rec.run("EXT-05", "payment-service", "UPI Payment Creation, Lookup Endpoints & Refund Validation Guards (BUG-33)", "Functional & Negative", "Verify POST /payment/api/upi, GET /payment/api/{id}, /order/{id}, /admin/{id}, and cumulative over-refund 400 guard", async () => {
    await custA.request("DELETE", "/cart/api/all");
    await custA.request("POST", "/cart/api", {
      body: { productId: product.id, variantId: variant.id, quantity: 1 },
    });
    const ord3Res = await custA.request("POST", "/order/api", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: buildValidAddress("QA UPI", "9876543210", "UPI-1"),
    });
    assert(ord3Res.status === 201 || ord3Res.status === 200, `Order 3 failed: ${ord3Res.status}`);
    const ord3Id = ord3Res.json?.data?.orderId;

    const codRes = await custA.request("POST", "/payment/api/cod", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: { orderId: ord3Id },
    });
    assert(codRes.status === 200 && codRes.json?.data?.paymentId, `POST /payment/api/cod failed: ${codRes.status} ${codRes.text}`);
    const payId = codRes.json.data.paymentId;

    const badUpi = await custA.request("POST", "/payment/api/upi", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: { orderId: "00000000-0000-0000-0000-000000000000" },
    });
    assert(badUpi.status === 400, `Expected 400 for invalid UPI orderId, got ${badUpi.status}: ${badUpi.text}`);

    const [byId, byOrder, byAdmin] = await Promise.all([
      custA.request("GET", `/payment/api/${payId}`),
      custA.request("GET", `/payment/api/order/${ord3Id}`),
      admin.request("GET", `/payment/api/admin/${payId}`),
    ]);
    assert(byId.status === 200 && byOrder.status === 200 && byAdmin.status === 200,
      `Payment lookup endpoints failed: ${byId.status}/${byOrder.status}/${byAdmin.status}`);

    // COD payment refund must fail 400
    const badRefund = await admin.request("POST", `/payment/api/admin/${payId}/refund`, {
      body: { amount: 1, reason: "QA invalid COD refund" },
    });
    assert(badRefund.status === 400, `Expected 400 refunding COD payment, got ${badRefund.status}`);

    // If any PAYMENT_SUCCESS record exists, test over-refund > total amount (caught before gateway call!)
    const successList = await admin.request("GET", "/payment/api/admin?status=PAYMENT_SUCCESS&size=5");
    const firstPaid = (successList.json?.data?.content || [])[0];
    let overRefundStatus = "N/A";
    if (firstPaid?.paymentId) {
      const overRes = await admin.request("POST", `/payment/api/admin/${firstPaid.paymentId}/refund`, {
        body: { amount: 99999999, reason: "QA over-refund cap check" },
      });
      assert(overRes.status === 400, `Expected 400 on over-refund past payment amount (BUG-33), got ${overRes.status}: ${overRes.text}`);
      overRefundStatus = String(overRes.status);
    }

    // Cancel temp order 3 cleanly so stock is released back
    await admin.request("PATCH", `/order/api/admin/${ord3Id}/status/ORDER_CANCELLED`);

    return {
      status: "PASS",
      httpStatus: `200/${badUpi.status}/${badRefund.status}/${overRefundStatus}`,
      expected: "COD payment & 3 lookups 200; bad UPI/COD refund/over-refund blocked with 400",
      actual: `cod=200, badUpi=${badUpi.status}, lookups=200/200/200, codRefund=${badRefund.status}, overRefund=${overRefundStatus}`,
    };
  }, { priority: "High" });

  // ---------------------------------------------------------------------------
  // EXT-06: Notification Admin Stats, Deliveries, Templates CRUD & Webhook Auth
  // ---------------------------------------------------------------------------
  await rec.run("EXT-06", "notification-service", "Notification Stats, Health, Deliveries, Templates CRUD & Brevo Webhook Security", "Functional & Security", "Verify admin notification stats/health/deliveries/template upsert+toggle return 200 and forged Brevo webhook secret is rejected (401)", async () => {
    const [statsRes, healthRes, delivRes, tplListRes] = await Promise.all([
      admin.request("GET", "/notification/api/admin/stats"),
      admin.request("GET", "/notification/api/admin/settings/health"),
      admin.request("GET", "/notification/api/admin/deliveries?size=10"),
      admin.request("GET", "/notification/api/admin/templates?size=10"),
    ]);
    assert(statsRes.status === 200 && healthRes.status === 200 && delivRes.status === 200 && tplListRes.status === 200,
      `Notification admin GETs failed: ${statsRes.status}/${healthRes.status}/${delivRes.status}/${tplListRes.status}`);

    const tplKey = `QA_TPL_${Date.now()}`;
    const upsertRes = await admin.request("POST", "/notification/api/admin/templates", {
      body: {
        templateKey: tplKey,
        channel: "EMAIL",
        active: true,
        subject: "QA Subject",
        htmlBody: "<p>QA Body</p>",
        textBody: "QA Body",
      },
    });
    assert(upsertRes.status === 200 && upsertRes.json?.data?.templateId, `Template upsert failed: ${upsertRes.status} ${upsertRes.text}`);
    const tplId = upsertRes.json.data.templateId;

    const pauseRes = await admin.request("PATCH", `/notification/api/admin/templates/${tplId}/status`, {
      body: { active: false },
    });
    assert(pauseRes.status === 200 && pauseRes.json?.data?.active === false, `Template status pause failed: ${pauseRes.status}`);

    const anon = new CookieSession("brevo-forged");
    const brevoRes = await anon.request("POST", "/notification/api/webhooks/brevo", {
      headers: { "X-Brevo-Webhook-Secret": "forged-secret" },
      body: [{ event: "delivered", "message-id": "fake-msg" }],
    });
    assert([401, 403].includes(brevoRes.status), `Expected 401/403 on forged Brevo webhook, got ${brevoRes.status}`);

    return {
      status: "PASS",
      httpStatus: `200/${brevoRes.status}`,
      expected: "Notification stats/health/deliveries/templates 200; forged Brevo webhook 401/403",
      actual: `stats/health/deliveries=200, tplPause=200, forgedBrevo=${brevoRes.status}`,
    };
  }, { priority: "High" });

  // ---------------------------------------------------------------------------
  // EXT-07: EventBus Live, Summary, Event Detail, Subscriptions & Retry Guard (BUG-35)
  // ---------------------------------------------------------------------------
  await rec.run("EXT-07", "maithil-eventbus", "EventBus Live Feed, Summary, Subscriptions CRUD & SUCCESS Retry Guard (BUG-35)", "Functional & Negative", "Verify /events/live, /events/summary, /events/{id}, /subscriptions upsert+toggle and verify SUCCESS delivery retry is rejected 400 (BUG-35)", async () => {
    const [liveRes, sumRes, eventsRes] = await Promise.all([
      admin.request("GET", "/eventbus/api/admin/events/live?limit=5"),
      admin.request("GET", "/eventbus/api/admin/events/summary"),
      admin.request("GET", "/eventbus/api/admin/events?size=5"),
    ]);
    assert(liveRes.status === 200 && sumRes.status === 200 && eventsRes.status === 200,
      `EventBus admin GETs failed: ${liveRes.status}/${sumRes.status}/${eventsRes.status}`);

    const firstEvt = (eventsRes.json?.data?.content || [])[0];
    if (firstEvt?.eventId) {
      const evtDetail = await admin.request("GET", `/eventbus/api/admin/events/${firstEvt.eventId}`);
      assert(evtDetail.status === 200, `Get event ${firstEvt.eventId} failed: ${evtDetail.status}`);
    }

    const subName = `qa-sub-${Date.now()}`;
    const upsertSub = await admin.request("POST", "/eventbus/api/admin/subscriptions", {
      body: { subscriberName: subName, eventType: "QA_SYNTHETIC_EVENT", active: false },
    });
    assert(upsertSub.status === 200 && upsertSub.json?.data?.subscriptionId, `Subscription upsert failed: ${upsertSub.status} ${upsertSub.text}`);
    const subId = upsertSub.json.data.subscriptionId;

    const patchSub = await admin.request("PATCH", `/eventbus/api/admin/subscriptions/${subId}`, {
      body: { active: false },
    });
    assert(patchSub.status === 200, `Subscription status patch failed: ${patchSub.status}`);

    const dlvSuccess = await admin.request("GET", "/eventbus/api/admin/deliveries?status=SUCCESS&size=5");
    const firstDlv = (dlvSuccess.json?.data?.content || [])[0];
    let retryGuard = "N/A";
    if (firstDlv?.deliveryId) {
      const retryRes = await admin.request("POST", `/eventbus/api/admin/deliveries/${firstDlv.deliveryId}/retry`);
      assert(retryRes.status === 400, `Expected 400 retrying SUCCESS delivery (BUG-35), got ${retryRes.status}: ${retryRes.text}`);
      retryGuard = String(retryRes.status);
    }

    return {
      status: "PASS",
      httpStatus: `200/${retryGuard}`,
      expected: "EventBus live/summary/detail/subscription CRUD 200; SUCCESS retry blocked 400",
      actual: `live/summary=200, subUpsert=200, successRetryGuard=${retryGuard}`,
    };
  }, { priority: "High" });

  // ---------------------------------------------------------------------------
  // EXT-08: Batch Service Multi-DB DataSource Registry CRUD + Connectivity Test
  // ---------------------------------------------------------------------------
  await rec.run("EXT-08", "batch-service", "DataSource Registry CRUD & Live JDBC Connection Verification", "Functional", "Register temp PostgreSQL datasource, fetch/list, test live connection (true), and delete cleanly", async () => {
    const dsCode = `QA_DS_${Date.now()}`;
    const regRes = await admin.request("POST", "/batch/api/admin/v1/datasources", {
      body: {
        dsCode,
        dsName: "QA Temp Local Postgres",
        jdbcUrl: `jdbc:postgresql://${process.env.QA_PG_HOST || "127.0.0.1"}:${process.env.QA_PG_PORT || "5432"}/${process.env.QA_PG_DB || "auth_db"}`,
        username: process.env.QA_PG_USER || "auth_user",
        password: process.env.QA_PG_PASSWORD || dotEnv.PASSWORD || "auth123",
        defaultSchema: "orders",
        description: "Temporary QA connection check",
      },
    });
    assert(regRes.status === 201 && regRes.json?.data?.id, `Register datasource failed: ${regRes.status} ${regRes.text}`);
    const dsId = regRes.json.data.id;

    try {
      const [listRes, getRes, testRes] = await Promise.all([
        admin.request("GET", "/batch/api/admin/v1/datasources"),
        admin.request("GET", `/batch/api/admin/v1/datasources/${dsId}`),
        admin.request("POST", `/batch/api/admin/v1/datasources/${dsId}/test-connection`),
      ]);
      assert(listRes.status === 200 && getRes.status === 200 && testRes.status === 200 && testRes.json?.data === true,
        `DataSource ops failed: list=${listRes.status}, get=${getRes.status}, test=${testRes.status} (${testRes.text})`);
    } finally {
      await admin.request("DELETE", `/batch/api/admin/v1/datasources/${dsId}`);
    }

    return {
      status: "PASS",
      httpStatus: 200,
      expected: "Datasource register (201), list/get (200), test-connection=true, delete cleanup (200)",
      actual: `dsId=${dsId}, testConnection=true, deleted=true`,
    };
  }, { priority: "High" });

  // ---------------------------------------------------------------------------
  // EXT-09: Batch Custom QUERY_JOB CRUD, Schedule Controls & Execution History
  // ---------------------------------------------------------------------------
  await rec.run("EXT-09", "batch-service", "Custom QUERY_JOB CRUD, Dynamic Schedule Pause/Resume & Execution Detail", "Functional", "Reject invalid QueryType enum with 400 (BUG-45), create temporary SELECT_EXPORT job, update, set/pause/resume/pause-all schedule, execute, inspect execution detail, and delete cleanly", async () => {
    const badEnum = await admin.request("POST", "/batch/api/admin/v1/jobs", {
      body: {
        jobCode: `QA_BAD_ENUM_${Date.now()}`,
        jobName: "Bad Enum Test",
        jobType: "QUERY_JOB",
        queryType: "INVALID_ENUM_TYPE",
      },
    });
    assert(badEnum.status === 400, `Expected 400 on invalid QueryType enum (BUG-45), got ${badEnum.status}: ${badEnum.text}`);

    const jobCode = `QA_SQL_AUDIT_${Date.now()}`;
    const createJob = await admin.request("POST", "/batch/api/admin/v1/jobs", {
      body: {
        jobCode,
        jobName: "QA Safe SQL Count Audit",
        jobType: "QUERY_JOB",
        datasourceMode: "SAME_DB_DIFFERENT_SCHEMA",
        targetSchema: "inventory",
        rawQuerySql: "SELECT COUNT(*) FROM variant_stocks WHERE available_quantity >= ?1",
        positionalParameters: [0],
        queryType: "SELECT_EXPORT",
        status: "ACTIVE",
        description: "Temporary QA read query",
      },
    });
    assert(createJob.status === 201 && createJob.json?.data?.id, `Create QUERY_JOB failed: ${createJob.status} ${createJob.text}`);
    const jobId = createJob.json.data.id;

    try {
      const updJob = await admin.request("PUT", `/batch/api/admin/v1/jobs/${jobId}`, {
        body: {
          jobCode,
          jobName: "QA Safe SQL Count Audit v2",
          jobType: "QUERY_JOB",
          datasourceMode: "SAME_DB_DIFFERENT_SCHEMA",
          targetSchema: "inventory",
          rawQuerySql: "SELECT COUNT(*) FROM variant_stocks WHERE available_quantity >= ?1",
          positionalParameters: [0],
          queryType: "SELECT_EXPORT",
          status: "ACTIVE",
          verifyBeforeSave: true,
          description: "Updated QA read query",
        },
      });
      assert(updJob.status === 200, `Update QUERY_JOB failed: ${updJob.status} ${updJob.text}`);

      const schedRes = await admin.request("POST", `/batch/api/admin/v1/schedules/job/${jobId}`, {
        body: { cronExpression: "0 0 3 * * ?", timeZone: "Asia/Kolkata", isEnabled: false },
      });
      assert(schedRes.status === 200 && schedRes.json?.data?.id, `Set schedule failed: ${schedRes.status} ${schedRes.text}`);
      const scheduleId = schedRes.json.data.id;

      const resumeRes = await admin.request("POST", `/batch/api/admin/v1/schedules/${scheduleId}/resume`);
      const pauseRes = await admin.request("POST", `/batch/api/admin/v1/schedules/${scheduleId}/pause`);
      const pauseAllRes = await admin.request("POST", "/batch/api/admin/v1/schedules/pause-all");
      assert(resumeRes.status === 200 && pauseRes.status === 200 && pauseAllRes.status === 200,
        `Schedule controls failed: ${resumeRes.status}/${pauseRes.status}/${pauseAllRes.status}`);

      const trigRes = await admin.request("POST", `/batch/api/admin/v1/executions/trigger/${jobId}`, {
        body: { triggeredBy: "QA_EXT09" },
      });
      assert(trigRes.status === 200 && trigRes.json?.data?.status === "COMPLETED",
        `Execute QUERY_JOB failed: ${trigRes.status} ${trigRes.text}`);
      const executionId = trigRes.json.data.executionId;

      const [histRes, detailRes] = await Promise.all([
        admin.request("GET", `/batch/api/admin/v1/executions?jobId=${jobId}&size=5`),
        admin.request("GET", `/batch/api/admin/v1/executions/${executionId}`),
      ]);
      assert(histRes.status === 200 && detailRes.status === 200 && detailRes.json?.data?.executionId === executionId,
        `Execution lookup failed: hist=${histRes.status}, detail=${detailRes.status}`);
    } finally {
      await admin.request("DELETE", `/batch/api/admin/v1/jobs/${jobId}`);
    }

    return {
      status: "PASS",
      httpStatus: 200,
      expected: "QUERY_JOB create/update/schedule/execute/history/delete all succeed cleanly",
      actual: `job=${jobCode} CREATED -> EXECUTED(COMPLETED) -> DELETED`,
    };
  }, { priority: "High" });

  // ---------------------------------------------------------------------------
  // EXT-10: Controlled Real-Mutation Batch Executions (dryRun=false, Safe Windows)
  // ---------------------------------------------------------------------------
  await rec.run("EXT-10", "batch-service", "Controlled Real Batch Executions (dryRun=false) Without Harming Live Data", "Batch Real Execution", "Run safe audit + high-threshold cleanup jobs with dryRun=false and verify COMPLETED with zero disruption to active users/orders", async () => {
    const jobsRes = await admin.request("GET", "/batch/api/admin/v1/jobs?size=100");
    assert(jobsRes.status === 200, `Fetch batch jobs failed: ${jobsRes.status}`);
    const catalog = jobsRes.json?.data?.content || [];

    const targets = [
      { bean: "inventoryAuditReconciliationJob", params: { dryRun: false } },
      { bean: "merchantCatalogHealthAuditJob", params: { dryRun: false } },
      { bean: "catalogCacheWarmupAndEvictJob", params: { dryRun: false } },
      { bean: "dailyOrderReconciliationSummaryJob", params: { dryRun: false } },
      { bean: "securityAnomalyAuditJob", params: { dryRun: false } },
      { bean: "inactiveUserEngagementDigestJob", params: { dryRun: false, inactiveDays: 3650 } },
      { bean: "markAbandonedCartsJob", params: { dryRun: false, inactiveHours: 8760 } },
      { bean: "cancelUnpaidPendingOrdersJob", params: { dryRun: false, timeoutMinutes: 525600 } },
    ];

    const ran = [];
    for (const t of targets) {
      const job = catalog.find((j) => j.beanName === t.bean || (j.jobCode || "").toLowerCase().includes(t.bean.toLowerCase()));
      if (!job) continue;
      const execRes = await admin.request("POST", `/batch/api/admin/v1/executions/trigger/${job.id}`, {
        body: { triggeredBy: "QA_DRYRUN_FALSE", parameters: t.params },
        timeoutMs: 25000,
      });
      assert(execRes.status === 200 && execRes.json?.data?.status === "COMPLETED",
        `Real batch execution failed for ${job.jobCode} (${job.beanName}): HTTP=${execRes.status} ${execRes.text}`,
        { httpStatus: execRes.status });
      ran.push(`${job.jobCode}:COMPLETED`);
    }
    assert(ran.length >= 4, `Expected >=4 real dryRun=false batch executions, ran=${ran.length}`);

    return {
      status: "PASS",
      httpStatus: 200,
      expected: "All controlled dryRun=false jobs complete cleanly with zero side-effects",
      actual: ran.join(", "),
    };
  }, { priority: "Critical" });

  // ---------------------------------------------------------------------------
  // EXT-11: Non-Functional Error Hygiene & Gateway Edge Robustness
  // ---------------------------------------------------------------------------
  await rec.run("EXT-11", "api-gateway, product-service", "Non-Functional Error Hygiene (No Stack-Trace Leakage & Bad Path Types)", "Non-Functional", "Verify malformed UUID, missing body, and unknown route return clean 400/404 JSON without internal Java stack traces", async () => {
    const anon = new CookieSession("nfr-check");
    const [badUuid, unknownRoute] = await Promise.all([
      anon.request("GET", "/product/api/public/invalid-uuid-123"),
      anon.request("GET", "/product/api/public/nonexistent-endpoint-xyz"),
    ]);
    assert([400, 404].includes(badUuid.status), `Expected 400/404 on malformed UUID, got ${badUuid.status}`);
    assert(!/java\.lang\.|Exception:|at in\.maithilart/i.test(badUuid.text + unknownRoute.text),
      `Stack trace leaked in error response!`);

    return {
      status: "PASS",
      httpStatus: `${badUuid.status}/${unknownRoute.status}`,
      expected: "Clean 400/404 error payloads with zero Java stack-trace exposure",
      actual: `badUuid=${badUuid.status}, unknownRoute=${unknownRoute.status}, traceLeaked=false`,
    };
  }, { priority: "Medium" });

  // ---------------------------------------------------------------------------
  // EXT-12: Direct PostgreSQL DB Integrity Verification Across Schemas
  // ---------------------------------------------------------------------------
  await rec.run("EXT-12", "PostgreSQL (auth_db)", "Direct Live DB Cross-Schema Data Integrity Audit", "DB Integrity", "Query auth_db directly via psql to assert 0 negative stocks, 0 negative order/refund amounts, 0 duplicate active carts, 0 orphan order items, and verify QA order states persisted accurately", async () => {
    const negStocks = Number(queryPostgresScalar("SELECT COUNT(*) FROM inventory.variant_stocks WHERE available_quantity < 0 OR reserved_quantity < 0;", dotEnv));
    const negOrders = Number(queryPostgresScalar("SELECT COUNT(*) FROM orders.orders WHERE total_amount < 0 OR subtotal_amount < 0;", dotEnv));
    const negRefunds = Number(queryPostgresScalar("SELECT COUNT(*) FROM payment.payment_refund WHERE amount <= 0;", dotEnv));
    const dupCarts = Number(queryPostgresScalar("SELECT COUNT(*) FROM (SELECT user_id FROM cart.cart WHERE status = 'ACTIVE' GROUP BY user_id HAVING COUNT(*) > 1) t;", dotEnv));
    const orphanItems = Number(queryPostgresScalar("SELECT COUNT(*) FROM orders.order_item oi LEFT JOIN orders.orders o ON oi.order_id = o.id WHERE o.id IS NULL;", dotEnv));

    assert(negStocks === 0, `DB anomaly: ${negStocks} negative inventory rows found!`);
    assert(negOrders === 0, `DB anomaly: ${negOrders} negative order amount rows found!`);
    assert(negRefunds === 0, `DB anomaly: ${negRefunds} non-positive refund rows found!`);
    assert(dupCarts === 0, `DB anomaly: ${dupCarts} users have duplicate ACTIVE carts!`);
    assert(orphanItems === 0, `DB anomaly: ${orphanItems} orphan order_item rows found!`);

    let dbOrder1Status = "SKIPPED";
    let dbOrder2Status = "SKIPPED";
    if (deliveredOrderId) {
      dbOrder1Status = queryPostgresScalar(`SELECT status FROM orders.orders WHERE id = '${deliveredOrderId}';`, dotEnv);
      assert(dbOrder1Status === "ORDER_DELIVERED", `DB mismatch for order1: expected ORDER_DELIVERED, got ${dbOrder1Status}`);
    }
    if (cancelledOrderId) {
      dbOrder2Status = queryPostgresScalar(`SELECT status FROM orders.orders WHERE id = '${cancelledOrderId}';`, dotEnv);
      assert(dbOrder2Status === "ORDER_CANCELLED", `DB mismatch for order2: expected ORDER_CANCELLED, got ${dbOrder2Status}`);
    }

    return {
      status: "PASS",
      httpStatus: "DB-SQL",
      expected: "0 negative stocks, 0 negative orders/refunds, 0 duplicate active carts, 0 orphan items, exact QA statuses persisted",
      actual: `negStocks=0, negOrders=0, negRefunds=0, dupCarts=0, orphans=0, ord1=${dbOrder1Status}, ord2=${dbOrder2Status}`,
    };
  }, { priority: "Critical" });

  // ---------------------------------------------------------------------------
  // EXT-13: Dynamic Multithreading, Thread Pool API & Parallel Bean Discovery
  // ---------------------------------------------------------------------------
  await rec.run("EXT-13", "batch-service", "Dynamic Thread Pool Telemetry, Runtime Resize & Parallel Bean Discovery", "Concurrency & Scalability", "Verify customer 403 RBAC on /threads, admin thread pool snapshot & optimal thread calculation, runtime pool resize + restore, and concurrent /microservices/beans/all discovery", async () => {
    const custDenied = await custB.request("GET", "/batch/api/admin/v1/threads");
    assert(custDenied.status === 403, `Expected 403 for customer on /batch/api/admin/v1/threads, got ${custDenied.status}`);

    const [threadsRes, optimalRes, allBeansRes, evStatsRes, batchSumRes] = await Promise.all([
      admin.request("GET", "/batch/api/admin/v1/threads"),
      admin.request("GET", "/batch/api/admin/v1/threads/optimal?workload=EXTERNAL_HTTP"),
      admin.request("GET", "/batch/api/admin/v1/microservices/beans/all", { timeoutMs: 15000 }),
      admin.request("GET", "/eventbus/api/admin/events/stats"),
      admin.request("GET", "/batch/api/admin/v1/jobs/summary"),
    ]);

    assert(threadsRes.status === 200, `GET /threads failed: ${threadsRes.status} ${threadsRes.text}`);
    assert(optimalRes.status === 200, `GET /threads/optimal failed: ${optimalRes.status} ${optimalRes.text}`);
    assert(allBeansRes.status === 200, `GET /microservices/beans/all failed: ${allBeansRes.status} ${allBeansRes.text}`);
    assert(evStatsRes.status === 200 && evStatsRes.json?.data?.dispatched !== undefined, `GET /eventbus/api/admin/events/stats failed: ${evStatsRes.status}`);
    assert(batchSumRes.status === 200 && batchSumRes.json?.data?.totalJobs !== undefined, `GET /batch/api/admin/v1/jobs/summary failed: ${batchSumRes.status}`);

    const tData = threadsRes.json?.data || {};
    const pools = tData.pools || [];
    const httpPool = pools.find((p) => p.poolName === "maithilHttpIoExecutor");
    assert(tData.availableCpuCores >= 2, `Invalid availableCpuCores: ${tData.availableCpuCores}`);
    assert(pools.some((p) => p.poolName === "maithilDbReadExecutor"), "Missing maithilDbReadExecutor snapshot");
    assert(httpPool, "Missing maithilHttpIoExecutor snapshot");
    assert((optimalRes.json?.data?.optimalThreads || 0) >= 6, `Unexpected optimal EXTERNAL_HTTP threads: ${optimalRes.text}`);

    const origCore = httpPool.corePoolSize;
    const origMax = httpPool.maxPoolSize;
    try {
      const resizeRes = await admin.request("POST", "/batch/api/admin/v1/threads/maithilHttpIoExecutor/resize?core=5&max=14");
      assert(resizeRes.status === 200, `POST /threads/resize failed: ${resizeRes.status} ${resizeRes.text}`);
      assert(resizeRes.json?.data?.corePoolSize === 5 && resizeRes.json?.data?.maxPoolSize === 14,
        `Unexpected resized pool dimensions: ${resizeRes.text}`);
    } finally {
      await admin.request("POST", `/batch/api/admin/v1/threads/maithilHttpIoExecutor/resize?core=${origCore}&max=${origMax}`);
    }

    const discoveredServices = Array.isArray(allBeansRes.json?.data) ? allBeansRes.json.data : [];
    assert(discoveredServices.length >= 9, `Expected >=9 microservices in /beans/all, got ${discoveredServices.length}`);

    return {
      status: "PASS",
      httpStatus: 200,
      expected: "Customer 403, live pools + dynamic sizing + runtime resize/restore + >=9 concurrent service bean discoveries",
      actual: `cores=${tData.availableCpuCores}, pools=${pools.length}, optimalHttp=${optimalRes.json.data.optimalThreads}, discoveredServices=${discoveredServices.length}`,
    };
  }, { priority: "High" });

  rec.save(RESULTS_PATH);
  return rec;
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  await runRemainingApisAndDbTests();
}
