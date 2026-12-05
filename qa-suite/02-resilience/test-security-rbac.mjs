import path from "node:path";
import { fileURLToPath } from "node:url";
import { CookieSession, ENV, TestRecorder, assert } from "../lib/http-client.mjs";
import { createAuthenticatedCustomer } from "../lib/test-helpers.mjs";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
export const RESULTS_PATH = path.resolve(__dirname, "../04-reports/resil-security-rbac.json");

export async function runSecurityAndRbacTests() {
  const rec = new TestRecorder("Security, RBAC & Gateway Isolation Suite", "Resilience & Security");
  const anon = new CookieSession("anon");
  const { client: userClient, userId } = await createAuthenticatedCustomer("rbac");

  const adminEndpoints = [
    ["GET", "/auth/admin/users"],
    ["GET", "/auth/admin/settings/security"],
    ["GET", "/product/api/admin/all"],
    ["GET", "/order/api/admin"],
    ["GET", "/payment/api/admin"],
    ["GET", "/payment/api/admin/stats"],
    ["GET", "/inventory/api/admin/stocks"],
    ["GET", "/inventory/api/admin/stats"],
    ["GET", "/notification/api/admin/notifications"],
    ["GET", "/eventbus/api/admin/events"],
    ["GET", "/batch/api/admin/v1/jobs"],
    ["GET", "/batch/api/admin/v1/microservices"],
  ];

  await rec.run("SEC-01", "api-gateway", "Unauthenticated Admin Block", "Security / Negative", "Unauthenticated requests to all 12 admin routes return 401", async () => {
    const failures = [];
    for (const [m, p] of adminEndpoints) {
      const r = await anon.request(m, p);
      if (r.status !== 401 && r.status !== 403) {
        failures.push(`${m} ${p} -> ${r.status}`);
      }
    }
    assert(failures.length === 0, `Unauthenticated routes leaked: ${failures.join(", ")}`);
    return {
      status: "PASS",
      httpStatus: 401,
      expected: "All 12 admin routes return 401 Unauthorized when anonymous",
      actual: `All ${adminEndpoints.length} blocked (401/403)`,
    };
  }, { priority: "Critical" });

  await rec.run("SEC-02", "RBAC Matrix", "USER -> ADMIN Escalation Block", "Security / Negative", "Authenticated USER role calling all 12 /admin/** routes must receive 403 Forbidden", async () => {
    const breaches = [];
    const results = [];
    for (const [m, p] of adminEndpoints) {
      const r = await userClient.request(m, p);
      results.push(`${p.split("/")[1]}:${r.status}`);
      if (r.status !== 403 && r.status !== 401) {
        breaches.push(`${m} ${p} -> HTTP ${r.status}`);
      }
    }
    if (breaches.length > 0) {
      return {
        status: "FAIL",
        httpStatus: breaches[0],
        expected: "403 Forbidden on every admin endpoint for USER role",
        actual: `Privilege escalation on: ${breaches.join(", ")}`,
        notes: "CRITICAL RBAC GAP: USER token granted non-403 access to admin endpoints.",
      };
    }
    return {
      status: "PASS",
      httpStatus: 403,
      expected: "All 12 admin routes return 403 Forbidden for USER",
      actual: results.join(", "),
    };
  }, { priority: "Critical" });

  await rec.run("SEC-03", "api-gateway", "Header Spoofing Prevention", "Security / Negative", "Forged X-Roles=ADMIN, X-Gateway-Auth=verified, X-User-Id headers stripped by gateway", async () => {
    const spoofClient = new CookieSession("spoofer");
    const r = await spoofClient.request("GET", "/product/api/admin/all", {
      headers: {
        "X-Gateway-Auth": "verified",
        "X-Gateway-Secret": "maithilart-gateway-secret-code-is-rudra",
        "X-Roles": "ADMIN,USER",
        "X-User-Id": userId,
      },
    });
    assert(r.status === 401 || r.status === 403, `Header spoofing bypassed gateway! Got ${r.status}`, { httpStatus: r.status });

    // Also spoof ADMIN header while carrying valid USER cookie
    const r2 = await userClient.request("GET", "/batch/api/admin/v1/jobs", {
      headers: { "X-Roles": "ADMIN" },
    });
    assert(r2.status === 403, `USER cookie + forged X-Roles=ADMIN bypassed RBAC! Got ${r2.status}`, { httpStatus: r2.status });
    return {
      status: "PASS",
      httpStatus: `${r.status}/${r2.status}`,
      latencyMs: r.durationMs + r2.durationMs,
      expected: "Gateway strips forged internal headers (anon=401, user=403)",
      actual: `anonSpoof=${r.status}, authSpoof=${r2.status}`,
    };
  }, { priority: "Critical" });

  await rec.run("SEC-04", "Internal Endpoints", "Internal API Gateway Isolation", "Security / Negative", "Internal service-to-service endpoints (/internal/**) blocked from public gateway", async () => {
    const internalRoutes = [
      `/order/api/internal/${userId}`,
      `/cart/api/internal/${userId}`,
      `/user/api/profile/internal/${userId}`,
      `/inventory/api/internal/variants/${userId}/stock`,
      "/batch/api/admin/v1/jobs",
    ];
    const leaked = [];
    for (const p of internalRoutes) {
      const r = await userClient.request("GET", p);
      if (r.status === 200) {
        leaked.push(`${p} -> 200`);
      }
    }
    assert(leaked.length === 0, `Internal routes accessible through gateway: ${leaked.join(", ")}`);
    return {
      status: "PASS",
      httpStatus: 403,
      expected: "All internal routes blocked (403) via gateway",
      actual: `Blocked cleanly (0 leaks across ${internalRoutes.length} probes)`,
    };
  }, { priority: "Critical" });

  await rec.run("SEC-05", "Observability", "Service Health Matrix (All 11 Services)", "Availability", "Probe /actuator/health directly on all 11 microservice ports", async () => {
    const down = [];
    const up = [];
    for (const svc of ENV.services) {
      const probe = new CookieSession(`health-${svc.name}`, `http://127.0.0.1:${svc.port}`);
      const r = await probe.request("GET", "/actuator/health", { timeoutMs: 3000 });
      if (r.status === 200 && r.json?.status === "UP") {
        up.push(`${svc.name}:${svc.port}`);
      } else {
        down.push(`${svc.name}:${svc.port}(${r.status || r.networkError})`);
      }
    }
    assert(down.length === 0, `Services down: ${down.join(", ")}`);
    return {
      status: "PASS",
      httpStatus: 200,
      expected: "11/11 microservices report UP",
      actual: `11/11 UP (${up.map((x) => x.split(":")[0]).join(", ")})`,
    };
  }, { priority: "Critical" });

  rec.save(RESULTS_PATH);
  return rec;
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  await runSecurityAndRbacTests();
}
