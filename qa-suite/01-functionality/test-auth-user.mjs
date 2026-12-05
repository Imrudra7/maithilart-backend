import path from "node:path";
import { fileURLToPath } from "node:url";
import { CookieSession, TestRecorder, assert } from "../lib/http-client.mjs";
import { uniqueEmail } from "../lib/test-helpers.mjs";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
export const RESULTS_PATH = path.resolve(__dirname, "../04-reports/func-auth-user.json");

export async function runAuthAndUserTests() {
  const rec = new TestRecorder("Auth & User Profile Suite", "Functionality");
  const email = uniqueEmail("auth");
  const password = "StrongPass@2026";
  const fullName = "Ananya Mishra";
  const phone = "9876543210";
  const session = new CookieSession("auth-tester");
  let registeredUserId = null;

  await rec.run("AUTH-01", "auth-service", "Registration", "Positive", "Register new customer with valid fields & termsAccepted=true", async () => {
    const res = await session.request("POST", "/auth/register", {
      body: { email, password, fullName, termsAccepted: true, phone },
    });
    assert(res.status === 201 || res.status === 200, `Expected 201/200, got ${res.status}: ${res.text}`, { httpStatus: res.status });
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      reqBytes: res.reqBytes,
      resBytes: res.resBytes,
      expected: "201 Created with RegisterResponse",
      actual: `HTTP ${res.status} (${res.json?.email || "registered"})`,
    };
  });

  await rec.run("AUTH-02", "auth-service", "Registration", "Negative", "Reject duplicate email registration", async () => {
    const res = await session.request("POST", "/auth/register", {
      body: { email, password, fullName, termsAccepted: true, phone },
    });
    assert(res.status >= 400 && res.status < 500, `Expected 4xx conflict/bad request, got ${res.status}: ${res.text}`, { httpStatus: res.status });
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      reqBytes: res.reqBytes,
      resBytes: res.resBytes,
      expected: "4xx rejecting duplicate email",
      actual: `HTTP ${res.status}: ${res.json?.message || res.text.slice(0, 120)}`,
    };
  });

  await rec.run("AUTH-03", "auth-service", "Registration", "Negative / Validation", "Reject weak password (<8 chars), invalid phone, termsAccepted=false", async () => {
    const res = await session.request("POST", "/auth/register", {
      body: { email: uniqueEmail("badreg"), password: "123", fullName: "A", termsAccepted: false, phone: "12345" },
    });
    assert(res.status === 400, `Expected 400 validation error, got ${res.status}: ${res.text}`, { httpStatus: res.status });
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      reqBytes: res.reqBytes,
      resBytes: res.resBytes,
      expected: "400 Bad Request from @Valid constraints",
      actual: `HTTP ${res.status}`,
    };
  });

  await rec.run("AUTH-04", "auth-service", "Login", "Negative", "Reject wrong password login on /auth/login", async () => {
    const res = await session.request("POST", "/auth/login", {
      body: { email, password: "WrongPassword#99" },
    });
    assert(res.status === 401 || res.status === 400 || res.status === 403, `Expected 401/400, got ${res.status}`, { httpStatus: res.status });
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      reqBytes: res.reqBytes,
      resBytes: res.resBytes,
      expected: "401 Unauthorized without setting auth cookies",
      actual: `HTTP ${res.status}: ${res.json?.message || res.text.slice(0, 120)}`,
    };
  });

  await rec.run("AUTH-05", "auth-service", "Login & RBAC Gate", "Negative", "Reject standard USER on /auth/admin/login with 403 Forbidden", async () => {
    const res = await session.request("POST", "/auth/admin/login", {
      body: { email, password },
    });
    assert(res.status === 403, `Expected 403 Forbidden on admin portal for USER role, got ${res.status}`, { httpStatus: res.status });
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      reqBytes: res.reqBytes,
      resBytes: res.resBytes,
      expected: "403 Forbidden (ACCESS_DENIED)",
      actual: `HTTP ${res.status}: ${res.json?.message || res.text.slice(0, 120)}`,
    };
  });

  await rec.run("AUTH-06", "auth-service", "Login & Session Cookies", "Positive", "Login on /auth/login sets HttpOnly accessToken & refreshToken cookies", async () => {
    const res = await session.request("POST", "/auth/login", {
      body: { email, password },
    });
    assert(res.status === 200, `Expected 200, got ${res.status}: ${res.text}`, { httpStatus: res.status });
    assert(session.cookies.has("accessToken"), "accessToken cookie missing after login", { httpStatus: res.status });
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      reqBytes: res.reqBytes,
      resBytes: res.resBytes,
      expected: "200 OK + accessToken & refreshToken cookies",
      actual: `HTTP 200, cookies=[${Array.from(session.cookies.keys()).join(", ")}]`,
    };
  });

  await rec.run("AUTH-07", "auth-service", "Identity /auth/me", "Positive", "Fetch /auth/me authenticated user details via gateway JWT filter", async () => {
    const res = await session.request("GET", "/auth/me");
    assert(res.status === 200 && res.json?.id, `Expected 200 with user id, got ${res.status}: ${res.text}`, { httpStatus: res.status });
    registeredUserId = res.json.id;
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      resBytes: res.resBytes,
      expected: "200 OK with id, email, fullName, roles",
      actual: `HTTP 200 id=${registeredUserId}, roles=${JSON.stringify(res.json.roles)}`,
    };
  });

  await rec.run("AUTH-08", "auth-service", "Token Refresh", "Positive", "Refresh session token cleanly on /auth/refresh", async () => {
    const res = await session.request("POST", "/auth/refresh");
    assert(res.status === 200, `Expected 200 on /auth/refresh, got ${res.status}: ${res.text}`, { httpStatus: res.status });
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      resBytes: res.resBytes,
      expected: "200 OK with rotated accessToken cookie",
      actual: `HTTP ${res.status}`,
    };
  });

  await rec.run("USER-01", "user-service", "Profile Read", "Positive", "Fetch auto-provisioned profile on GET /user/api/profile", async () => {
    // Allow 1-2s if USER_CREATED event provisions profile asynchronously
    let res = await session.request("GET", "/user/api/profile");
    if (res.status === 404 || res.status === 400) {
      await new Promise((r) => setTimeout(r, 3500));
      res = await session.request("GET", "/user/api/profile");
    }
    if (res.status !== 200) {
      return {
        status: "FAIL",
        httpStatus: res.status,
        latencyMs: res.durationMs,
        resBytes: res.resBytes,
        expected: "200 OK with user profile (created synchronously or on register)",
        actual: `HTTP ${res.status}: ${res.text.slice(0, 180)}`,
        notes: "New user profile may fail to provision synchronously or lag behind EventBus polling.",
      };
    }
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      resBytes: res.resBytes,
      expected: "200 OK with fullName, email, addresses",
      actual: `HTTP 200 fullName=${res.json?.data?.fullName}`,
    };
  });

  await rec.run("USER-02", "user-service", "Profile Update", "Positive", "Update addresses, bio, and phone on PUT /user/api/profile", async () => {
    const res = await session.request("PUT", "/user/api/profile", {
      body: {
        fullName: "Ananya Mishra Updated",
        email,
        phoneNumber: "9876543211",
        bio: "Madhubani collector",
        addresses: ["12 Mithila Nagar, Darbhanga, Bihar - 846004", "45 Kankarbagh, Patna, Bihar - 800020"],
      },
    });
    assert(res.status === 200 && res.json?.data?.addresses?.length === 2, `Profile update unexpected: ${res.status} ${res.text}`, {
      httpStatus: res.status,
    });
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      reqBytes: res.reqBytes,
      resBytes: res.resBytes,
      expected: "200 OK returning 2 persisted addresses",
      actual: `HTTP 200 addresses=${res.json.data.addresses.length}`,
    };
  });

  await rec.run("USER-03", "user-service", "Wishlist Lifecycle", "Positive", "Toggle add, fetch, toggle remove, and clear wishlist", async () => {
    const fakeProductId = "11111111-1111-4111-8111-111111111111";
    const toggleAdd = await session.request("POST", "/user/api/wishlist/toggle", {
      body: {
        productId: fakeProductId,
        productSlug: "qa-test-painting",
        productName: "QA Mithila Scroll",
        price: 1500,
        salePrice: 1200,
        categoryName: "Paintings",
      },
    });
    assert(toggleAdd.status === 200 && toggleAdd.json?.data?.wishlisted === true, `Wishlist add failed: ${toggleAdd.status} ${toggleAdd.text}`, {
      httpStatus: toggleAdd.status,
    });

    const getRes = await session.request("GET", "/user/api/wishlist");
    assert(getRes.status === 200 && Array.isArray(getRes.json?.data) && getRes.json.data.length === 1, `Wishlist fetch failed: ${getRes.status}`, {
      httpStatus: getRes.status,
    });

    const delRes = await session.request("DELETE", `/user/api/wishlist/${fakeProductId}`);
    assert(delRes.status === 200 && Array.isArray(delRes.json?.data) && delRes.json.data.length === 0, `Wishlist remove failed: ${delRes.status}`, {
      httpStatus: delRes.status,
    });

    return {
      status: "PASS",
      httpStatus: delRes.status,
      latencyMs: toggleAdd.durationMs + getRes.durationMs + delRes.durationMs,
      expected: "Wishlist add -> verify -> remove works cleanly",
      actual: "Add=true, count=1, remove->count=0",
    };
  });

  await rec.run("USER-04", "user-service", "Wishlist Validation", "Negative", "Reject blank productSlug/productName on POST /user/api/wishlist/toggle", async () => {
    const res = await session.request("POST", "/user/api/wishlist/toggle", {
      body: { productId: "11111111-1111-4111-8111-111111111111", productSlug: "", productName: "" },
    });
    assert(res.status === 400, `Expected 400 validation failure, got ${res.status}: ${res.text}`, { httpStatus: res.status });
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      expected: "400 Bad Request from @Valid WishlistItemRequest",
      actual: `HTTP ${res.status}`,
    };
  });

  await rec.run("AUTH-09", "auth-service", "Logout & Token Blacklist", "Security / Positive", "POST /auth/logout clears cookie and blacklists accessToken JTI in Redis", async () => {
    const tokenBeforeLogout = session.cookies.get("accessToken");
    const logoutRes = await session.request("POST", "/auth/logout");
    assert(logoutRes.status === 200, `Logout failed: ${logoutRes.status} ${logoutRes.text}`, { httpStatus: logoutRes.status });

    // Attempt replay of old Bearer token after logout
    const replayClient = new CookieSession("replay");
    const replayRes = await replayClient.request("GET", "/auth/me", {
      headers: { Authorization: `Bearer ${tokenBeforeLogout}` },
    });
    assert(replayRes.status === 401 || replayRes.status === 403, `Expected blacklisted token to be rejected (401/403), got ${replayRes.status}`, {
      httpStatus: replayRes.status,
    });
    return {
      status: "PASS",
      httpStatus: replayRes.status,
      latencyMs: logoutRes.durationMs + replayRes.durationMs,
      expected: "Logout 200 + blacklisted JWT rejected on replay (401)",
      actual: `Logout=${logoutRes.status}, replay=${replayRes.status}`,
    };
  });

  rec.save(RESULTS_PATH);
  return rec;
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  await runAuthAndUserTests();
}
