import path from "node:path";
import { fileURLToPath } from "node:url";
import { CookieSession, TestRecorder, assert } from "../lib/http-client.mjs";
import { createAuthenticatedCustomer, uniqueEmail } from "../lib/test-helpers.mjs";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
export const RESULTS_PATH = path.resolve(__dirname, "../04-reports/func-notifications.json");

export async function runNotificationTests() {
  const rec = new TestRecorder("Notification & Preferences Suite", "Functionality");
  const { client } = await createAuthenticatedCustomer("notif");
  const anon = new CookieSession("newsletter");

  await rec.run("NOTIF-01", "notification-service", "Get Preferences", "Positive", "GET /notification/api/preferences returns channel & topic settings", async () => {
    const res = await client.request("GET", "/notification/api/preferences");
    assert(res.status === 200 && res.json?.data, `Preferences fetch failed: ${res.status} ${res.text}`, { httpStatus: res.status });
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      resBytes: res.resBytes,
      expected: "200 OK with preference flags",
      actual: `emailEnabled=${res.json.data.emailEnabled}, smsEnabled=${res.json.data.smsEnabled}`,
    };
  });

  await rec.run("NOTIF-02", "notification-service", "Update Preferences", "Positive", "PUT /notification/api/preferences persists channel opt-outs", async () => {
    const res = await client.request("PUT", "/notification/api/preferences", {
      body: {
        emailEnabled: false,
        whatsappEnabled: false,
        smsEnabled: false,
        pushEnabled: true,
        orderUpdates: true,
        cartReminders: false,
        promotions: false,
      },
    });
    assert(res.status === 200 && res.json?.data?.emailEnabled === false, `Preferences update failed: ${res.status}`, {
      httpStatus: res.status,
    });
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      expected: "200 OK persisting updated channel flags",
      actual: `emailEnabled=${res.json.data.emailEnabled}, promotions=${res.json.data.promotions}`,
    };
  });

  await rec.run("NOTIF-03", "notification-service", "My Notifications History", "Positive", "GET /notification/api/my returns paginated user notifications", async () => {
    const res = await client.request("GET", "/notification/api/my?page=0&size=20");
    assert(res.status === 200, `Fetch my notifications failed: ${res.status} ${res.text}`, { httpStatus: res.status });
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      resBytes: res.resBytes,
      expected: "200 OK",
      actual: `HTTP 200`,
    };
  });

  await rec.run("NOTIF-04", "notification-service", "Public Newsletter & Unsubscribe", "Positive + Negative", "Subscribe newsletter then test unsubscribe with valid & invalid token", async () => {
    const newsEmail = uniqueEmail("news");
    const sub = await anon.request("POST", "/notification/api/public/newsletter/subscribe", {
      body: { email: newsEmail, fullName: "QA Newsletter Reader" },
    });
    assert(sub.status === 200, `Subscribe failed: ${sub.status} ${sub.text}`, { httpStatus: sub.status });

    const token = sub.json?.data?.unsubscribeToken;
    const badUnsub = await anon.request("POST", "/notification/api/public/unsubscribe?token=invalid-token-xyz");
    assert(badUnsub.status >= 400 && badUnsub.status < 500, `Invalid unsubscribe token did not return 4xx: ${badUnsub.status}`);

    let unsubStatus = "-";
    if (token) {
      const goodUnsub = await anon.request(
        "POST",
        `/notification/api/public/unsubscribe?token=${encodeURIComponent(token)}&topic=PROMOTIONS`
      );
      unsubStatus = String(goodUnsub.status);
      assert(goodUnsub.status === 200, `Valid unsubscribe failed: ${goodUnsub.status}`);
    }

    return {
      status: "PASS",
      httpStatus: 200,
      latencyMs: sub.durationMs + badUnsub.durationMs,
      expected: "Subscribe 200, invalid token 4xx, valid unsubscribe 200",
      actual: `sub=${sub.status}, invalidToken=${badUnsub.status}, validUnsub=${unsubStatus}`,
    };
  });

  rec.save(RESULTS_PATH);
  return rec;
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  await runNotificationTests();
}
