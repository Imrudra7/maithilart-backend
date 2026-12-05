import http from 'k6/http';
import { check, sleep } from 'k6';

const BASE_URL = __ENV.BASE_URL || 'http://127.0.0.1:8083';

// Dawn -> Morning -> Afternoon -> Peak Evening -> Dusk Cooldown
export const options = {
  scenarios: {
    dawn_to_dusk: {
      executor: 'ramping-vus',
      startVUs: 5,
      stages: [
        { duration: '5s', target: 10 },   // Dawn
        { duration: '10s', target: 35 },  // Morning build-up
        { duration: '15s', target: 80 },  // Afternoon peak
        { duration: '15s', target: 200 }, // Dusk flash sale / peak surge
        { duration: '10s', target: 15 },  // Night cooldown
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
  const res = http.get(`${BASE_URL}/product/api/public/all`);
  let slugs = [];
  try {
    slugs = (JSON.parse(res.body)?.data || []).map((p) => p.slug).filter(Boolean);
  } catch {}
  return { slugs };
}

export default function (data) {
  const cat = http.get(`${BASE_URL}/product/api/public/category/list`);
  check(cat, { 'cat list 200': (r) => r.status === 200 });

  const prod = http.get(`${BASE_URL}/product/api/public/all`);
  check(prod, { 'catalog all 200': (r) => r.status === 200 });

  if (data.slugs && data.slugs.length > 0) {
    const slug = data.slugs[Math.floor(Math.random() * data.slugs.length)];
    const detail = http.get(`${BASE_URL}/product/api/public/slug/${slug}`);
    check(detail, { 'detail 200': (r) => r.status === 200 });
  }
  sleep(0.3);
}
