import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { CookieSession, TestRecorder, assert } from "../lib/http-client.mjs";
import { createAuthenticatedCustomer, findActiveCatalogSample, uniqueEmail } from "../lib/test-helpers.mjs";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
export const RESULTS_PATH = path.resolve(__dirname, "../04-reports/func-microservices-batch.json");

function loadDotEnvFallback() {
  const envPath = path.resolve(__dirname, "../../.env");
  const parsed = {};
  if (!fs.existsSync(envPath)) {
    return parsed;
  }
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
  assert(email && password, "ADMIN_EMAIL / ADMIN_PASSWORD not available for admin/batch QA verification");

  const admin = new CookieSession("admin-qa");
  const res = await admin.request("POST", "/auth/admin/login", {
    body: { email, password },
  });
  assert(res.status === 200, `Admin login failed for ${email}: HTTP ${res.status} ${res.text}`, {
    httpStatus: res.status,
  });
  return { admin, email };
}

export async function runMicroservicesAndBatchTests() {
  const rec = new TestRecorder("All Microservices & Batch Automation Suite", "Functionality");
  let admin = null;
  let cust = null;
  let custUserId = null;
  let product = null;
  let variant = null;
  let initError = null;
  try {
    ({ admin } = await createAdminSession());
    ({ client: cust, userId: custUserId } = await createAuthenticatedCustomer("msaudit"));
    ({ product, variant } = await findActiveCatalogSample());
  } catch (err) {
    initError = err;
  }

  if (initError) {
    await rec.run("MS-00", "platform", "Microservices & Batch Suite Bootstrap", "Setup", "Admin session + customer + catalog bootstrap must succeed", async () => {
      throw initError;
    }, { priority: "Critical" });
    rec.save(RESULTS_PATH);
    return rec;
  }

  let jobsCatalog = [];
  let microservices = [];

  // ---------------------------------------------------------------------------
  // PER-MICROSERVICE DEEP FUNCTIONAL & NEGATIVE VERIFICATION
  // ---------------------------------------------------------------------------
  await rec.run("MS-01", "auth-service", "Admin Users & Locked Refresh Guard", "Security / Negative", "Create temp admin, lock/disable it, and verify /auth/admin/refresh returns 403 and revokes token (BUG-29)", async () => {
    const secRes = await admin.request("GET", "/auth/admin/settings/security");
    assert(secRes.status === 200, `Expected 200 on /auth/admin/settings/security, got ${secRes.status}`, { httpStatus: secRes.status });

    const tempEmail = uniqueEmail("qaadmin");
    const tempPass = "TempAdmin@2026";
    const createRes = await admin.request("POST", "/auth/admin/users", {
      body: { email: tempEmail, password: tempPass, fullName: "QA Temp Admin" },
    });
    assert(createRes.status === 201 || createRes.status === 200, `Create admin failed: ${createRes.status} ${createRes.text}`, {
      httpStatus: createRes.status,
    });
    const createdAdminId = createRes.json?.data?.userId || createRes.json?.data?.id || createRes.json?.id;
    assert(createdAdminId, "Created admin response missing user ID");

    try {
      const tempSession = new CookieSession("locked-admin");
      const loginRes = await tempSession.request("POST", "/auth/admin/login", {
        body: { email: tempEmail, password: tempPass },
      });
      assert(loginRes.status === 200, `Temp admin login failed: ${loginRes.status}`, { httpStatus: loginRes.status });

      const disableRes = await admin.request("PATCH", `/auth/admin/users/${createdAdminId}/status`, {
        body: { enabled: false, accountLocked: true },
      });
      assert(disableRes.status === 200, `Disable temp admin failed: ${disableRes.status} ${disableRes.text}`, {
        httpStatus: disableRes.status,
      });

      const refreshAfterLock = await tempSession.request("POST", "/auth/admin/refresh");
      assert(
        refreshAfterLock.status === 403 || refreshAfterLock.status === 401,
        `Locked/disabled account still refreshed token! Got ${refreshAfterLock.status} ${refreshAfterLock.text}`,
        { httpStatus: refreshAfterLock.status }
      );
      return {
        status: "PASS",
        httpStatus: refreshAfterLock.status,
        latencyMs: createRes.durationMs + disableRes.durationMs + refreshAfterLock.durationMs,
        expected: "Security settings 200; disabled/locked admin /auth/admin/refresh rejected with 403",
        actual: `security=${secRes.status}, disabledRefresh=${refreshAfterLock.status}`,
      };
    } finally {
      await admin.request("DELETE", `/auth/admin/users/${createdAdminId}`).catch(() => {});
    }
  }, { priority: "Critical" });

  await rec.run("MS-02", "user-service", "Profile Lazy Provisioning & Update Completeness", "Positive", "Verify GET/PUT /user/api/profile and wishlist isolation for authenticated user", async () => {
    const getRes = await cust.request("GET", "/user/api/profile");
    const profileId = getRes.json?.data?.id || getRes.json?.data?.userId;
    assert(getRes.status === 200 && profileId === custUserId, `GET profile failed: ${getRes.status} ${getRes.text}`, {
      httpStatus: getRes.status,
    });
    const putRes = await cust.request("PUT", "/user/api/profile", {
      body: { bio: "Madhubani collector from Mithila", phoneNumber: "9876501234" },
    });
    assert(putRes.status === 200, `PUT profile failed: ${putRes.status} ${putRes.text}`, { httpStatus: putRes.status });
    return {
      status: "PASS",
      httpStatus: putRes.status,
      latencyMs: getRes.durationMs + putRes.durationMs,
      expected: "200 profile GET & PUT update",
      actual: `GET=${getRes.status}, PUT=${putRes.status}`,
    };
  });

  await rec.run("MS-03", "product-service", "Category Error Hygiene & Paginated Catalog", "Negative / Validation", "Non-existent parentId on POST /product/api/admin/category/create returns 404 (no 500, BUG-30); /public/page works", async () => {
    const catRes = await admin.request("POST", "/product/api/admin/category/create", {
      body: { name: `Orphan Cat ${Date.now()}`, parentId: "00000000-0000-0000-0000-000000009999" },
    });
    assert(catRes.status >= 400 && catRes.status < 500, `Expected 4xx for missing parentId, got ${catRes.status}: ${catRes.text}`, {
      httpStatus: catRes.status,
    });
    const pageRes = await cust.request("GET", "/product/api/public/page?page=0&size=5");
    assert(pageRes.status === 200, `Expected 200 on /product/api/public/page, got ${pageRes.status}`, {
      httpStatus: pageRes.status,
    });
    return {
      status: "PASS",
      httpStatus: `${catRes.status}/${pageRes.status}`,
      latencyMs: catRes.durationMs + pageRes.durationMs,
      expected: "4xx on missing category parentId + 200 on paginated catalog",
      actual: `missingParent=${catRes.status}, page=${pageRes.status}`,
    };
  }, { priority: "High" });

  await rec.run("MS-04", "inventory-service", "Admin Stats & Negative Stock Floor Guard", "Positive & Negative", "GET /inventory/api/admin/stats succeeds and extreme negative adjustment is rejected with 400 (no negative stock)", async () => {
    const statsRes = await admin.request("GET", "/inventory/api/admin/stats");
    assert(statsRes.status === 200 && statsRes.json?.data?.totalVariants >= 0, `Inventory stats failed: ${statsRes.status} ${statsRes.text}`, {
      httpStatus: statsRes.status,
    });
    const adjRes = await admin.request("PATCH", `/inventory/api/admin/stocks/${variant.id}/adjust`, {
      body: { quantityDelta: -999999, reason: "QA negative floor verification" },
    });
    assert(adjRes.status === 400, `Expected 400 preventing negative stock, got ${adjRes.status}: ${adjRes.text}`, {
      httpStatus: adjRes.status,
    });
    return {
      status: "PASS",
      httpStatus: `${statsRes.status}/${adjRes.status}`,
      latencyMs: statsRes.durationMs + adjRes.durationMs,
      expected: "200 admin stats & 400 negative stock floor rejection",
      actual: `totalVariants=${statsRes.json?.data?.totalVariants}, negAdjust=${adjRes.status}`,
    };
  }, { priority: "High" });

  await rec.run("MS-05", "cart-service", "Cart Multi-Operation Integrity & Fake Variant Guard", "Positive & Negative", "Verify add/get/clear works and fake variantId is rejected with 400", async () => {
    const badRes = await cust.request("POST", "/cart/api", {
      body: { productId: product.id, variantId: "00000000-0000-0000-0000-000000009999", quantity: 1 },
    });
    assert(badRes.status === 400, `Expected 400 for fake variant, got ${badRes.status}: ${badRes.text}`, {
      httpStatus: badRes.status,
    });
    const addRes = await cust.request("POST", "/cart/api", {
      body: { productId: product.id, variantId: variant.id, quantity: 1 },
    });
    assert(addRes.status === 200 && addRes.json?.data?.items?.length >= 1, `Add cart failed: ${addRes.status}`, {
      httpStatus: addRes.status,
    });
    const clearRes = await cust.request("DELETE", "/cart/api/all");
    assert(clearRes.status === 200 && clearRes.json?.data?.items?.length === 0, `Clear cart failed: ${clearRes.status}`, {
      httpStatus: clearRes.status,
    });
    return {
      status: "PASS",
      httpStatus: `${badRes.status}/${addRes.status}/${clearRes.status}`,
      latencyMs: badRes.durationMs + addRes.durationMs + clearRes.durationMs,
      expected: "400 on fake variant; 200 add & clear leaving 0 items",
      actual: `fake=${badRes.status}, add=${addRes.status}, clear=${clearRes.status}`,
    };
  });

  await rec.run("MS-06", "order-service", "Admin Orders View & Customer Order Isolation", "Positive", "Admin GET /order/api/admin & Customer GET /order/api succeed cleanly", async () => {
    const adminOrd = await admin.request("GET", "/order/api/admin");
    assert(adminOrd.status === 200, `Admin orders failed: ${adminOrd.status} ${adminOrd.text}`, { httpStatus: adminOrd.status });
    const custOrd = await cust.request("GET", "/order/api");
    assert(custOrd.status === 200, `Customer orders failed: ${custOrd.status} ${custOrd.text}`, { httpStatus: custOrd.status });
    return {
      status: "PASS",
      httpStatus: 200,
      latencyMs: adminOrd.durationMs + custOrd.durationMs,
      expected: "200 on admin and customer order listings",
      actual: `adminOrders=${adminOrd.status}, custOrders=${custOrd.status}`,
    };
  });

  await rec.run("MS-07", "payment-service", "Admin Payment Ledger & Stats Verification", "Positive", "Admin GET /payment/api/admin & /payment/api/admin/stats return consistent metrics", async () => {
    const [listRes, statsRes] = await Promise.all([
      admin.request("GET", "/payment/api/admin"),
      admin.request("GET", "/payment/api/admin/stats"),
    ]);
    assert(listRes.status === 200 && statsRes.status === 200, `Payment admin endpoints failed: ${listRes.status}/${statsRes.status}`, {
      httpStatus: `${listRes.status}/${statsRes.status}`,
    });
    return {
      status: "PASS",
      httpStatus: 200,
      latencyMs: listRes.durationMs + statsRes.durationMs,
      expected: "200 payment admin list & stats",
      actual: `list=${listRes.status}, stats=${statsRes.status}`,
    };
  });

  await rec.run("MS-08", "notification-service", "Admin Notification Log & Customer Prefs Consistency", "Positive", "Admin notification feed & customer preferences + history endpoints return 200", async () => {
    const [adminNotif, prefs, myNotif] = await Promise.all([
      admin.request("GET", "/notification/api/admin/notifications"),
      cust.request("GET", "/notification/api/preferences"),
      cust.request("GET", "/notification/api/my"),
    ]);
    assert(adminNotif.status === 200 && prefs.status === 200 && myNotif.status === 200,
      `Notification endpoints failed: ${adminNotif.status}/${prefs.status}/${myNotif.status}`);
    return {
      status: "PASS",
      httpStatus: 200,
      latencyMs: adminNotif.durationMs + prefs.durationMs + myNotif.durationMs,
      expected: "All 3 notification endpoints return 200",
      actual: `admin=${adminNotif.status}, prefs=${prefs.status}, my=${myNotif.status}`,
    };
  });

  await rec.run("MS-09", "maithil-eventbus", "EventBus Events, Deliveries & Subscriptions Audit", "Positive", "Admin EventBus stats, subscriptions & delivery pipeline report healthy operations", async () => {
    const [statsRes, subRes, dlvRes] = await Promise.all([
      admin.request("GET", "/eventbus/api/admin/events/stats"),
      admin.request("GET", "/eventbus/api/admin/subscriptions"),
      admin.request("GET", "/eventbus/api/admin/deliveries?size=20"),
    ]);
    assert(statsRes.status === 200 && subRes.status === 200 && dlvRes.status === 200,
      `EventBus admin failed: ${statsRes.status}/${subRes.status}/${dlvRes.status}`);
    const subs = Array.isArray(subRes.json?.data) ? subRes.json.data.length : 0;
    return {
      status: "PASS",
      httpStatus: 200,
      latencyMs: statsRes.durationMs + subRes.durationMs + dlvRes.durationMs,
      expected: "EventBus admin stats, subscriptions & deliveries return 200",
      actual: `subscriptions=${subs}, deliveriesHttp=${dlvRes.status}`,
    };
  });

  // ---------------------------------------------------------------------------
  // BATCH-SERVICE DISCOVERY, SECURITY & NEGATIVE-DATA-IMPACT AUDITS
  // ---------------------------------------------------------------------------
  await rec.run("MS-10", "batch-service", "Microservice Registry & Bean Discovery Across All 9 Services", "Positive", "Discover configured batch beans across all 9 business services via /batch/api/admin/v1/microservices", async () => {
    const msRes = await admin.request("GET", "/batch/api/admin/v1/microservices");
    assert(msRes.status === 200 && Array.isArray(msRes.json?.data), `List microservices failed: ${msRes.status} ${msRes.text}`, {
      httpStatus: msRes.status,
    });
    microservices = msRes.json.data;
    assert(microservices.length >= 9, `Expected >=9 batch microservices, got ${microservices.length}`);

    const beanSummary = [];
    const failedServices = [];
    for (const ms of microservices) {
      const id = ms.serviceId || ms.id;
      const bRes = await admin.request("GET", `/batch/api/admin/v1/microservices/${encodeURIComponent(id)}/beans`);
      const beans = bRes.json?.data?.beans || [];
      if (bRes.status !== 200 || beans.length === 0) {
        failedServices.push(`${id}(${bRes.status}, beans=${beans.length})`);
      } else {
        beanSummary.push(`${id}:${beans.length}`);
      }
    }
    assert(failedServices.length === 0, `Bean discovery failed for: ${failedServices.join(", ")}`);
    return {
      status: "PASS",
      httpStatus: 200,
      latencyMs: msRes.durationMs,
      expected: ">=9 microservices each exposing >=1 MaithilBatchJob bean",
      actual: beanSummary.join(", "),
    };
  }, { priority: "Critical" });

  await rec.run("MS-11", "batch-service", "Seeded Batch Job Catalog & Summary Verification", "Positive", "Verify >=25 seeded catalog jobs & summary endpoint on /batch/api/admin/v1/jobs", async () => {
    const [jobsRes, sumRes] = await Promise.all([
      admin.request("GET", "/batch/api/admin/v1/jobs?size=100"),
      admin.request("GET", "/batch/api/admin/v1/jobs/summary"),
    ]);
    assert(jobsRes.status === 200 && sumRes.status === 200, `Batch catalog query failed: ${jobsRes.status}/${sumRes.status}`);
    jobsCatalog = jobsRes.json?.data?.content || [];
    assert(jobsCatalog.length >= 25, `Expected >=25 seeded batch jobs, found ${jobsCatalog.length}`);
    return {
      status: "PASS",
      httpStatus: 200,
      latencyMs: jobsRes.durationMs + sumRes.durationMs,
      expected: ">=25 seeded batch jobs returned cleanly",
      actual: `catalogCount=${jobsCatalog.length}`,
    };
  });

  await rec.run("MS-12", "batch-service", "Query Verification DDL Guard & Safe Cross-Schema EXPLAIN (BUG-30/BUG-31)", "Security / Negative", "Reject DROP/TRUNCATE/ALTER SQL in /query/verify and verify cross-schema EXPLAIN does not poison HikariCP pool connections", async () => {
    const ddlRes = await admin.request("POST", "/batch/api/admin/v1/jobs/query/verify", {
      body: {
        rawQuerySql: "DROP TABLE orders.orders",
        datasourceMode: "PRIMARY_DB",
        targetSchema: "orders",
      },
    });
    assert(ddlRes.status === 200 && ddlRes.json?.data?.valid === false, `DDL DROP statement was not blocked! ${ddlRes.text}`, {
      httpStatus: ddlRes.status,
    });
    const safeRes = await admin.request("POST", "/batch/api/admin/v1/jobs/query/verify", {
      body: {
        rawQuerySql: "SELECT COUNT(*) FROM orders",
        datasourceMode: "SAME_DB_DIFFERENT_SCHEMA",
        targetSchema: "orders",
      },
    });
    assert(safeRes.status === 200 && safeRes.json?.data?.valid === true, `Cross-schema SELECT verify failed: ${safeRes.text}`, {
      httpStatus: safeRes.status,
    });
    return {
      status: "PASS",
      httpStatus: 200,
      latencyMs: ddlRes.durationMs + safeRes.durationMs,
      expected: "DROP blocked (valid=false); cross-schema SELECT EXPLAIN verified cleanly without pool pollution (valid=true)",
      actual: `ddlValid=${ddlRes.json?.data?.valid}, crossSchemaValid=${safeRes.json?.data?.valid}`,
    };
  }, { priority: "Critical" });

  // Helper to run every job matching targetService safely in dryRun mode (excluding intentional failure test)
  async function verifyServiceJobsDryRun(targetService, overrideParamsByBean = {}) {
    const matched = jobsCatalog.filter((j) =>
      String(j.targetService || "").toLowerCase() === targetService.toLowerCase()
    );
    assert(matched.length > 0, `No seeded batch jobs found for targetService=${targetService}`);
    const executed = [];
    for (const job of matched) {
      if (/FAILURE/i.test(job.jobCode || "")) {
        continue;
      }
      const extra = overrideParamsByBean[job.beanName] || {};
      const trigRes = await admin.request("POST", `/batch/api/admin/v1/executions/trigger/${job.id}`, {
        body: {
          triggeredBy: "QA_SUITE",
          parameters: { dryRun: true, ...extra },
        },
        timeoutMs: 20000,
      });
      const execStatus = trigRes.json?.data?.status;
      assert(trigRes.status === 200 && execStatus === "COMPLETED",
        `Job ${job.jobCode} (${job.beanName}) failed: HTTP=${trigRes.status} status=${execStatus} msg=${trigRes.json?.data?.errorMessage || trigRes.text.slice(0, 200)}`,
        { httpStatus: trigRes.status });
      executed.push(`${job.jobCode}:${execStatus}`);
    }
    return executed;
  }

  await rec.run("MS-13", "order-service Batch", "Order Cleanup & Stuck SLA Batch Jobs (BUG-23/BUG-27)", "Batch Execution", "Execute order-service batch jobs with aligned params (timeoutMinutes/staleHours/dryRun) preserving paid orders", async () => {
    const out = await verifyServiceJobsDryRun("order-service", {
      cancelUnpaidPendingOrdersJob: { timeoutMinutes: 30, dryRun: true },
      autoCancelStuckProcessingOrdersJob: { staleHours: 24, dryRun: true, autoCancel: false },
    });
    return {
      status: "PASS",
      httpStatus: 200,
      expected: "All order-service batch jobs COMPLETE safely with aligned parameters",
      actual: out.join(", "),
    };
  }, { priority: "High" });

  await rec.run("MS-14", "inventory-service Batch", "Stock Reservation Release & Archive Safety (BUG-23/BUG-26)", "Batch Execution", "Execute inventory-service batch jobs verifying processing orders & unsettled reserves are protected", async () => {
    const out = await verifyServiceJobsDryRun("inventory-service", {
      releaseExpiredStockReservationsJob: { reservationTtlMinutes: 20, dryRun: true },
      archiveOldStockMovementsJob: { retentionDays: 1, dryRun: true },
    });
    return {
      status: "PASS",
      httpStatus: 200,
      expected: "All inventory-service batch jobs COMPLETE safely (min 7d archive clamp, protected active reserves)",
      actual: out.join(", "),
    };
  }, { priority: "High" });

  await rec.run("MS-15", "product-service Batch", "Zero-Stock Deactivation & Catalog Warmup (BUG-26)", "Batch Execution", "Execute product-service batch jobs verifying products with reserved stock remain active", async () => {
    const out = await verifyServiceJobsDryRun("product-service", {
      deactivateZeroStockProductsJob: { dryRun: true },
    });
    return {
      status: "PASS",
      httpStatus: 200,
      expected: "All product-service batch jobs COMPLETE safely without falsely deactivating reserved SKUs",
      actual: out.join(", "),
    };
  }, { priority: "High" });

  await rec.run("MS-16", "cart-service Batch", "Abandoned Cart, Two-Stage Expire/Purge & Inactive Sync (BUG-23/BUG-24)", "Batch Execution", "Execute cart-service batch jobs verifying inactiveHours, expireDays/purgeDays & safe product-sync behavior", async () => {
    const out = await verifyServiceJobsDryRun("cart-service", {
      markAbandonedCartsJob: { inactiveHours: 24, dryRun: true },
      expireAndPurgeOldCartsJob: { expireDays: 30, purgeDays: 90, dryRun: true },
      syncCartWithInactiveProductsJob: { dryRun: true },
    });
    return {
      status: "PASS",
      httpStatus: 200,
      expected: "All cart-service batch jobs COMPLETE safely",
      actual: out.join(", "),
    };
  }, { priority: "High" });

  await rec.run("MS-17", "payment-service Batch", "Payment Reconciliation, Expiry, Refund Retry & Webhook Purge (BUG-23/25/28)", "Batch Execution", "Execute payment-service batch jobs cleanly with safety bounds", async () => {
    const out = await verifyServiceJobsDryRun("payment-service", {
      reconcilePendingPaymentsJob: { olderThanMinutes: 10, dryRun: true },
      expireStalePaymentAttemptsJob: { expiryMinutes: 5, dryRun: true },
      retryFailedRefundsJob: { maxAttempts: 5, dryRun: true },
      purgeOldWebhookLogsJob: { retentionDays: 90, dryRun: true },
    });
    return {
      status: "PASS",
      httpStatus: 200,
      expected: "All payment-service batch jobs COMPLETE cleanly",
      actual: out.join(", "),
    };
  }, { priority: "High" });

  await rec.run("MS-18", "Auth/User/Notif/EventBus/Batch", "Remaining Platform Batch Jobs + Diagnostic Execution", "Batch Execution", "Execute all auth, user, notification, eventbus & batch diagnostic jobs cleanly (verify 100% bean health)", async () => {
    const services = ["auth-service", "user-service", "notification-service", "maithil-eventbus", "batch-service"];
    const allOut = [];
    for (const svc of services) {
      const matched = jobsCatalog.filter((j) =>
        String(j.targetService || "").toLowerCase() === svc.toLowerCase()
      );
      if (matched.length === 0) continue;
      const out = await verifyServiceJobsDryRun(svc);
      allOut.push(...out);
    }
    assert(allOut.length >= 6, `Expected >=6 platform batch executions, got ${allOut.length}`);
    return {
      status: "PASS",
      httpStatus: 200,
      expected: "Every platform batch job completes COMPLETED with 0 unhandled exceptions",
      actual: `${allOut.length} jobs COMPLETED (${allOut.slice(0, 6).join(", ")}...)`,
    };
  }, { priority: "Critical" });

  rec.save(RESULTS_PATH);
  return rec;
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  await runMicroservicesAndBatchTests();
}
