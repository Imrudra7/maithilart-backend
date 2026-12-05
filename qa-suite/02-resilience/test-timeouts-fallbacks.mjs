import path from "node:path";
import { fileURLToPath } from "node:url";
import { CookieSession, TestRecorder, assert } from "../lib/http-client.mjs";
import { createAuthenticatedCustomer, uniqueEmail } from "../lib/test-helpers.mjs";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
export const RESULTS_PATH = path.resolve(__dirname, "../04-reports/resil-timeouts-fallbacks.json");

export async function runTimeoutAndFallbackTests() {
  const rec = new TestRecorder("Timeouts, Fallbacks & Error Handling Suite", "Resilience & Fallbacks");
  const anon = new CookieSession("edge");
  const qa = await createAuthenticatedCustomer("edge");

  await rec.run("RES-01", "api-gateway", "Malformed JSON Fallback", "Negative / Error Handling", "Sending broken JSON must return 400 Bad Request, never 500", async () => {
    const res = await anon.request("POST", "/auth/login", {
      headers: { "Content-Type": "application/json" },
      body: "{bad-json:",
    });
    if (res.status >= 500) {
      return {
        status: "FAIL",
        httpStatus: res.status,
        latencyMs: res.durationMs,
        expected: "400 Bad Request",
        actual: `HTTP ${res.status}`,
      };
    }
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      expected: "400 Bad Request",
      actual: `HTTP ${res.status}`,
    };
  });

  await rec.run("RES-02", "auth-service", "SQLi / XSS Input Sanitization", "Security / Negative", "SQL injection in login & XSS payload in profile should not cause 500 or bypass auth", async () => {
    const sqli = await anon.request("POST", "/auth/login", {
      body: { email: "' OR '1'='1", password: "' OR '1'='1" },
    });
    assert(sqli.status >= 400 && sqli.status < 500, `SQLi probe unexpected status: ${sqli.status}`, { httpStatus: sqli.status });

    const xss = await qa.client.request("PUT", "/user/api/profile", {
      body: {
        fullName: `<script>alert(1)</script>`,
        email: qa.email,
        phoneNumber: "9876543210",
        bio: "Test <img src=x onerror=alert(1)>",
        addresses: ["12 Road, Darbhanga - 846004"],
      },
    });
    return {
      status: xss.status === 200 ? "WARN" : "PASS",
      httpStatus: `${sqli.status}/${xss.status}`,
      latencyMs: sqli.durationMs + xss.durationMs,
      expected: "SQLi rejected (401/400); raw HTML tags stripped or rejected on profile inputs",
      actual: `SQLi=${sqli.status}, XSS_stored=${xss.status}`,
      notes: xss.status === 200 ? "Backend stores unsanitized <script> / <img onerror> strings in profile; relies purely on React JSX escaping." : "",
    };
  });

  await rec.run("RES-03", "user-service", "Large Payload Boundary (50KB Bio)", "Boundary / Data Scaling", "Oversized 50KB profile string tests DB column limits & graceful error handling", async () => {
    const huge = "A".repeat(50000);
    const res = await qa.client.request("PUT", "/user/api/profile", {
      body: { fullName: qa.fullName, email: qa.email, phoneNumber: "9876543210", bio: huge, addresses: [] },
    });
    if (res.status >= 500) {
      return {
        status: "KNOWN_BUG",
        httpStatus: res.status,
        latencyMs: res.durationMs,
        reqBytes: res.reqBytes,
        expected: "400 Validation error (max length constraint on DTO)",
        actual: `HTTP 500 (unhandled DB varchar overflow / constraint error)`,
        notes: "UserProfileRequest lacks @Size max bounds, causing 500 SQL truncation instead of 400.",
      };
    }
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      reqBytes: res.reqBytes,
      expected: "Clean 400 or 200 without 500",
      actual: `HTTP ${res.status}`,
    };
  }, { dataScale: "Large (50KB)" });

  await rec.run("RES-04", "auth-service", "Exposed Debug Endpoint Audit", "Security / Audit", "GET /auth/test-failure debug endpoint must not throw unhandled 500 in prod", async () => {
    const res = await anon.request("GET", "/auth/test-failure");
    if (res.status !== 404 && res.status !== 401 && res.status !== 403) {
      return {
        status: "KNOWN_BUG",
        httpStatus: res.status,
        latencyMs: res.durationMs,
        expected: "Endpoint removed in production (404) or secured",
        actual: `HTTP ${res.status}: ${res.text.slice(0, 120)}`,
        notes: "AuthController.testFailure() throws RuntimeException('Boom') publicly.",
      };
    }
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      expected: "404/401/403",
      actual: `HTTP ${res.status}`,
    };
  });

  await rec.run("RES-05", "api-gateway", "Rate Limiter Brute-Force Check", "Security / Scalability", "Send 60 rapid POST /auth/login attempts; verify whether gateway throttles (429)", async () => {
    const probe = new CookieSession("ratelimit");
    let got429 = 0;
    const t0 = performance.now();
    const responses = await Promise.all(
      Array.from({ length: 60 }, () =>
        probe.request("POST", "/auth/login", {
          body: { email: uniqueEmail("bf"), password: "wrongpassword" },
        })
      )
    );
    for (const r of responses) {
      if (r.status === 429) got429++;
    }
    const elapsed = Math.round(performance.now() - t0);
    if (got429 === 0) {
      return {
        status: "KNOWN_BUG",
        httpStatus: "0x429 / 60",
        latencyMs: elapsed,
        expected: "Login endpoint enforces rate limit (429 Too Many Requests) after burst",
        actual: `0/60 throttled (statuses=${responses[0]?.status})`,
        notes: "RATE_LIMIT_MAX_REQUESTS defaults to 100000 and RateLimitService uses Duration.ofMinutes(window) despite RATE_LIMIT_WINDOW_SECONDS=1.",
      };
    }
    return {
      status: "PASS",
      httpStatus: 429,
      latencyMs: elapsed,
      expected: "429 Too Many Requests on burst",
      actual: `Throttled ${got429}/60 requests`,
    };
  }, { priority: "Critical" });

  await rec.run("RES-06", "api-gateway", "Tight Client Timeout & SLA Probe", "Timeouts / Resilience", "Verify public catalog & categories stay within 1500ms SLA", async () => {
    const rCat = await anon.request("GET", "/product/api/public/category/tree", { timeoutMs: 1500 });
    const rProd = await anon.request("GET", "/product/api/public/all", { timeoutMs: 3000 });
    assert(!rCat.timedOut && rCat.status === 200, `Category tree timed out or failed: ${rCat.status}`);
    assert(!rProd.timedOut && rProd.status === 200, `Product list timed out or failed: ${rProd.status}`);
    return {
      status: rCat.durationMs > 1200 || rProd.durationMs > 1500 ? "WARN" : "PASS",
      httpStatus: 200,
      latencyMs: Math.max(rCat.durationMs, rProd.durationMs),
      resBytes: rCat.resBytes + rProd.resBytes,
      expected: "Cat <1500ms, Catalog <3000ms",
      actual: `Cat=${rCat.durationMs}ms, Catalog=${rProd.durationMs}ms`,
    };
  });

  rec.save(RESULTS_PATH);
  return rec;
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  await runTimeoutAndFallbackTests();
}
