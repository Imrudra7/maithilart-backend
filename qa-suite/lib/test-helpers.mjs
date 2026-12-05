import { CookieSession, assert } from "./http-client.mjs";

export function uniqueEmail(prefix = "qa") {
  const rand = Math.random().toString(36).slice(2, 8);
  return `${prefix}.${Date.now()}.${rand}@example.com`;
}

export async function createAuthenticatedCustomer(prefix = "qa") {
  const email = uniqueEmail(prefix);
  const password = "QaPassword@123";
  const fullName = `QA Tester ${prefix}`;
  const phone = `98${Math.floor(10000000 + Math.random() * 89999999)}`;

  const client = new CookieSession(email);
  const reg = await client.request("POST", "/auth/register", {
    body: {
      email,
      password,
      fullName,
      termsAccepted: true,
      phone,
    },
  });
  assert(reg.status === 201 || reg.status === 200, `Register failed for ${email}: HTTP ${reg.status} ${reg.text}`, {
    httpStatus: reg.status,
  });

  const login = await client.request("POST", "/auth/login", {
    body: { email, password },
  });
  assert(login.status === 200, `Login failed for ${email}: HTTP ${login.status} ${login.text}`, {
    httpStatus: login.status,
  });

  const me = await client.request("GET", "/auth/me");
  assert(me.status === 200 && me.json?.id, `Fetch /auth/me failed: HTTP ${me.status} ${me.text}`, {
    httpStatus: me.status,
  });

  return {
    client,
    email,
    password,
    fullName,
    phone,
    userId: me.json.id,
  };
}

export async function findActiveCatalogSample(client = new CookieSession("catalog")) {
  const res = await client.request("GET", "/product/api/public/all");
  assert(res.status === 200 && Array.isArray(res.json?.data), `Failed to fetch public products: HTTP ${res.status}`, {
    httpStatus: res.status,
  });
  const products = res.json.data;
  const candidate = products.find(
    (p) =>
      Array.isArray(p.variants) &&
      p.variants.some((v) => Number(v.salePrice ?? v.price ?? 0) > 0 && Number(v.stockQuantity ?? 1) > 0)
  );
  assert(candidate, "No active product with positive-price variant found in public catalog");
  const variant =
    candidate.variants.find((v) => Number(v.salePrice ?? v.price ?? 0) > 0 && Number(v.stockQuantity ?? 1) > 0) ||
    candidate.variants[0];
  return { products, product: candidate, variant };
}

export function buildValidAddress(name = "QA Tester", phone = "9876543210", suffix = "Lane 1") {
  return {
    fullName: name,
    phoneNumber: phone,
    addressLine1: `QA House ${suffix}, Sakhwar`,
    addressLine2: "Near Station",
    landmark: "Mithila Gate",
    city: "Darbhanga",
    state: "Bihar",
    country: "India",
    postalCode: "846004",
  };
}
