import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
export const ENV = JSON.parse(
  fs.readFileSync(path.resolve(__dirname, "../config/env.json"), "utf8")
);

export class CookieSession {
  constructor(name = "anon", baseUrl = ENV.baseUrl) {
    this.name = name;
    this.baseUrl = baseUrl.replace(/\/+$/, "");
    this.cookies = new Map();
  }

  _updateCookies(headers) {
    const setCookies =
      typeof headers.getSetCookie === "function"
        ? headers.getSetCookie()
        : headers.get("set-cookie")
        ? [headers.get("set-cookie")]
        : [];
    for (const raw of setCookies) {
      if (!raw) continue;
      const firstPart = raw.split(";")[0];
      const eq = firstPart.indexOf("=");
      if (eq > 0) {
        const k = firstPart.slice(0, eq).trim();
        const v = firstPart.slice(eq + 1).trim();
        if (v === "" || /max-age=0/i.test(raw)) {
          this.cookies.delete(k);
        } else {
          this.cookies.set(k, v);
        }
      }
    }
  }

  cookieHeader() {
    if (this.cookies.size === 0) return "";
    return Array.from(this.cookies.entries())
      .map(([k, v]) => `${k}=${v}`)
      .join("; ");
  }

  async request(method, urlPath, { body = undefined, headers = {}, timeoutMs = ENV.timeouts.defaultMs } = {}) {
    const url = urlPath.startsWith("http") ? urlPath : `${this.baseUrl}${urlPath}`;
    const reqHeaders = { ...headers };
    const cookieStr = this.cookieHeader();
    if (cookieStr && !reqHeaders["Cookie"]) {
      reqHeaders["Cookie"] = cookieStr;
    }

    let payload;
    if (body !== undefined) {
      if (typeof body === "string") {
        payload = body;
      } else {
        payload = JSON.stringify(body);
        if (!reqHeaders["Content-Type"]) {
          reqHeaders["Content-Type"] = "application/json";
        }
      }
    }

    const reqBytes = payload ? Buffer.byteLength(payload, "utf8") : 0;
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), timeoutMs);
    const t0 = performance.now();

    try {
      const res = await fetch(url, {
        method,
        headers: reqHeaders,
        body: payload,
        signal: controller.signal,
      });
      this._updateCookies(res.headers);
      const text = await res.text();
      const durationMs = Math.round((performance.now() - t0) * 100) / 100;
      const resBytes = Buffer.byteLength(text || "", "utf8");
      let json = null;
      try {
        json = text ? JSON.parse(text) : null;
      } catch {
        json = null;
      }
      return {
        ok: res.ok,
        status: res.status,
        headers: Object.fromEntries(res.headers.entries()),
        text,
        json,
        durationMs,
        reqBytes,
        resBytes,
        timedOut: false,
        networkError: null,
      };
    } catch (err) {
      const durationMs = Math.round((performance.now() - t0) * 100) / 100;
      return {
        ok: false,
        status: 0,
        headers: {},
        text: "",
        json: null,
        durationMs,
        reqBytes,
        resBytes: 0,
        timedOut: err?.name === "AbortError",
        networkError: String(err?.message || err),
      };
    } finally {
      clearTimeout(timer);
    }
  }
}

export class TestRecorder {
  constructor(suiteName, category) {
    this.suiteName = suiteName;
    this.category = category;
    this.results = [];
    this.startedAt = new Date().toISOString();
  }

  async run(tcId, moduleName, flow, scenarioType, title, fn, { dataScale = "Small", priority = "High" } = {}) {
    const t0 = performance.now();
    try {
      const outcome = await fn();
      const durationMs = Math.round((performance.now() - t0) * 100) / 100;
      const status = outcome?.status || "PASS";
      this.results.push({
        tcId,
        suite: this.suiteName,
        category: this.category,
        module: moduleName,
        flow,
        scenarioType,
        priority,
        dataScale,
        title,
        status,
        httpStatus: outcome?.httpStatus ?? "",
        latencyMs: outcome?.latencyMs ?? durationMs,
        reqBytes: outcome?.reqBytes ?? 0,
        resBytes: outcome?.resBytes ?? 0,
        expected: outcome?.expected || "",
        actual: outcome?.actual || "",
        notes: outcome?.notes || "",
      });
      const tag = status === "PASS" ? "[PASS]" : status === "WARN" ? "[WARN]" : status === "KNOWN_BUG" ? "[BUG ]" : "[FAIL]";
      console.log(`${tag} ${tcId} (${moduleName}) - ${title} [${outcome?.httpStatus ?? "-"} / ${outcome?.latencyMs ?? durationMs}ms]`);
    } catch (err) {
      const durationMs = Math.round((performance.now() - t0) * 100) / 100;
      this.results.push({
        tcId,
        suite: this.suiteName,
        category: this.category,
        module: moduleName,
        flow,
        scenarioType,
        priority,
        dataScale,
        title,
        status: "FAIL",
        httpStatus: err?.httpStatus ?? "",
        latencyMs: durationMs,
        reqBytes: 0,
        resBytes: 0,
        expected: err?.expected || "Test assertion should pass",
        actual: String(err?.message || err),
        notes: err?.stack ? String(err.stack).split("\n").slice(0, 3).join(" | ") : "",
      });
      console.log(`[FAIL] ${tcId} (${moduleName}) - ${title}: ${err?.message || err}`);
    }
  }

  save(outPath) {
    fs.mkdirSync(path.dirname(outPath), { recursive: true });
    fs.writeFileSync(
      outPath,
      JSON.stringify(
        {
          suiteName: this.suiteName,
          category: this.category,
          startedAt: this.startedAt,
          finishedAt: new Date().toISOString(),
          summary: {
            total: this.results.length,
            pass: this.results.filter((r) => r.status === "PASS").length,
            fail: this.results.filter((r) => r.status === "FAIL").length,
            bug: this.results.filter((r) => r.status === "KNOWN_BUG").length,
            warn: this.results.filter((r) => r.status === "WARN").length,
          },
          results: this.results,
        },
        null,
        2
      ),
      "utf8"
    );
  }
}

export function assert(cond, msg, extra = {}) {
  if (!cond) {
    const err = new Error(msg);
    Object.assign(err, extra);
    throw err;
  }
}

export async function waitForGatewayReady(maxWaitMs = 15000) {
  const client = new CookieSession("health");
  const deadline = Date.now() + maxWaitMs;
  while (Date.now() < deadline) {
    const res = await client.request("GET", "/actuator/health", { timeoutMs: 3000 });
    if (res.status === 200) return true;
    await new Promise((r) => setTimeout(r, 500));
  }
  return false;
}
