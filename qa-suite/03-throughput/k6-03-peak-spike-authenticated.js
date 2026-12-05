import http from 'k6/http';
import { check, sleep } from 'k6';

const BASE_URL = __ENV.BASE_URL || 'http://127.0.0.1:8083';

export const options = {
  scenarios: {
    peak_authenticated: {
      executor: 'ramping-vus',
      startVUs: 10,
      stages: [
        { duration: '5s', target: 40 },
        { duration: '15s', target: 100 },
        { duration: '5s', target: 10 },
      ],
      gracefulRampDown: '5s',
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.05'],
    http_req_duration: ['p(95)<2500'],
  },
};

export function setup() {
  const email = `k6.load.${Date.now()}@example.com`;
  const password = 'QaPassword@123';
  http.post(
    `${BASE_URL}/auth/register`,
    JSON.stringify({
      email,
      password,
      fullName: 'K6 Peak Tester',
      termsAccepted: true,
      phone: '9876543210',
    }),
    { headers: { 'Content-Type': 'application/json' } }
  );
  const login = http.post(
    `${BASE_URL}/auth/login`,
    JSON.stringify({ email, password }),
    { headers: { 'Content-Type': 'application/json' } }
  );
  let cookieHeader = '';
  const setCookie = login.headers['Set-Cookie'];
  if (setCookie) {
    const parts = Array.isArray(setCookie) ? setCookie : [setCookie];
    cookieHeader = parts.map((c) => c.split(';')[0]).join('; ');
  }

  // Prime cart with 1 active product so GET /cart/api works cleanly under load
  const prods = http.get(`${BASE_URL}/product/api/public/all`);
  try {
    const p = (JSON.parse(prods.body)?.data || []).find((x) => x.variants?.length > 0);
    if (p && cookieHeader) {
      http.post(
        `${BASE_URL}/cart/api`,
        JSON.stringify({ productId: p.id, variantId: p.variants[0].id, quantity: 1 }),
        { headers: { 'Content-Type': 'application/json', Cookie: cookieHeader } }
      );
    }
  } catch {}
  return { cookieHeader };
}

export default function (data) {
  const headers = data.cookieHeader ? { Cookie: data.cookieHeader } : {};
  const rMe = http.get(`${BASE_URL}/auth/me`, { headers });
  check(rMe, { 'auth/me 200': (r) => r.status === 200 });

  const rCart = http.get(`${BASE_URL}/cart/api`, { headers });
  check(rCart, { 'cart 200': (r) => r.status === 200 });

  const rOrders = http.get(`${BASE_URL}/order/api`, { headers });
  check(rOrders, { 'orders 200': (r) => r.status === 200 });

  const rWish = http.get(`${BASE_URL}/user/api/wishlist`, { headers });
  check(rWish, { 'wishlist 200': (r) => r.status === 200 });

  const rNotif = http.get(`${BASE_URL}/notification/api/preferences`, { headers });
  check(rNotif, { 'notif prefs 200': (r) => r.status === 200 });

  sleep(0.3);
}
