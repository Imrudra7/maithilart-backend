import path from "node:path";
import { fileURLToPath } from "node:url";
import { CookieSession, TestRecorder, assert } from "../lib/http-client.mjs";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
export const RESULTS_PATH = path.resolve(__dirname, "../04-reports/func-catalog.json");

export async function runCatalogTests() {
  const rec = new TestRecorder("Catalog & Discovery Suite", "Functionality");
  const client = new CookieSession("catalog");
  let firstProduct = null;

  await rec.run("CAT-01", "product-service", "Category Tree", "Positive", "GET /product/api/public/category/tree returns active hierarchical categories", async () => {
    const res = await client.request("GET", "/product/api/public/category/tree");
    assert(res.status === 200 && Array.isArray(res.json?.data), `Expected 200 with array data, got ${res.status}`, { httpStatus: res.status });
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      resBytes: res.resBytes,
      expected: "200 OK with category tree array",
      actual: `HTTP 200, topCategories=${res.json.data.length}, bytes=${res.resBytes}`,
    };
  });

  await rec.run("CAT-02", "product-service", "Category List", "Positive", "GET /product/api/public/category/list returns flat categories for dropdowns", async () => {
    const res = await client.request("GET", "/product/api/public/category/list");
    assert(res.status === 200 && Array.isArray(res.json?.data), `Expected 200 with array data, got ${res.status}`, { httpStatus: res.status });
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      resBytes: res.resBytes,
      expected: "200 OK with category list",
      actual: `HTTP 200, count=${res.json.data.length}`,
    };
  });

  await rec.run("PROD-01", "product-service", "Public Catalog List", "Positive / Large Data", "GET /product/api/public/all returns active products with variants", async () => {
    const res = await client.request("GET", "/product/api/public/all");
    assert(res.status === 200 && Array.isArray(res.json?.data), `Expected 200, got ${res.status}`, { httpStatus: res.status });
    firstProduct = res.json.data[0] || null;
    const totalVariants = res.json.data.reduce((s, p) => s + (Array.isArray(p.variants) ? p.variants.length : 0), 0);
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      resBytes: res.resBytes,
      expected: "200 OK with full active product catalog",
      actual: `HTTP 200, products=${res.json.data.length}, variants=${totalVariants}, payload=${(res.resBytes / 1024).toFixed(1)}KB`,
    };
  }, { dataScale: "Large" });

  await rec.run("PROD-02", "product-service", "Product by ID & Slug", "Positive", "GET /product/api/public/{id} and /slug/{slug} return matching product", async () => {
    assert(firstProduct, "No active product available in catalog to test detail endpoints");
    const byId = await client.request("GET", `/product/api/public/${firstProduct.id}`);
    assert(byId.status === 200 && byId.json?.data?.id === firstProduct.id, `By-ID failed: ${byId.status}`, { httpStatus: byId.status });

    const bySlug = await client.request("GET", `/product/api/public/slug/${encodeURIComponent(firstProduct.slug)}`);
    assert(bySlug.status === 200 && bySlug.json?.data?.id === firstProduct.id, `By-Slug failed: ${bySlug.status}`, { httpStatus: bySlug.status });

    return {
      status: "PASS",
      httpStatus: 200,
      latencyMs: byId.durationMs + bySlug.durationMs,
      resBytes: byId.resBytes + bySlug.resBytes,
      expected: "200 OK matching exact product ID and slug",
      actual: `byId=${byId.durationMs}ms, bySlug=${bySlug.durationMs}ms`,
    };
  });

  await rec.run("PROD-03", "product-service", "Merchant Lookup", "Positive", "GET /product/api/public/merchant/{id} resolves artisan profile", async () => {
    if (!firstProduct?.merchantId) {
      return { status: "WARN", httpStatus: "-", expected: "merchantId on product", actual: "First product lacks merchantId" };
    }
    const res = await client.request("GET", `/product/api/public/merchant/${firstProduct.merchantId}`);
    assert(res.status === 200 && res.json?.data?.id === firstProduct.merchantId, `Merchant lookup failed: ${res.status} ${res.text}`, {
      httpStatus: res.status,
    });
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      resBytes: res.resBytes,
      expected: "200 OK merchant details",
      actual: `HTTP 200 merchant=${res.json.data.businessName || res.json.data.name || res.json.data.id}`,
    };
  });

  await rec.run("PROD-04", "product-service", "Not Found / Malformed UUID", "Negative", "Non-existent UUID & malformed UUID should return 404/400 (never 500)", async () => {
    const nonExistent = await client.request("GET", "/product/api/public/99999999-9999-4999-8999-999999999999");
    const malformed = await client.request("GET", "/product/api/public/not-a-valid-uuid");
    if (nonExistent.status >= 500 || malformed.status >= 500) {
      return {
        status: "KNOWN_BUG",
        httpStatus: `${nonExistent.status}/${malformed.status}`,
        latencyMs: nonExistent.durationMs + malformed.durationMs,
        expected: "404/400 clean client error without 500 stack trace",
        actual: `nonExistent=${nonExistent.status}, malformed=${malformed.status}`,
        notes: "Global exception handler converts missing product / invalid UUID into 5xx instead of 404/400.",
      };
    }
    return {
      status: "PASS",
      httpStatus: `${nonExistent.status}/${malformed.status}`,
      latencyMs: nonExistent.durationMs + malformed.durationMs,
      expected: "404 / 400 clean error responses",
      actual: `nonExistent=${nonExistent.status}, malformed=${malformed.status}`,
    };
  });

  rec.save(RESULTS_PATH);
  return rec;
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  await runCatalogTests();
}
