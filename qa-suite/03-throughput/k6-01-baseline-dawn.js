import http from 'k6/http';
import { check, sleep } from 'k6';

const BASE_URL = __ENV.BASE_URL || 'http://127.0.0.1:8083';

export const options = {
  vus: 5,
  duration: '15s',
  thresholds: {
    http_req_failed: ['rate<0.02'],
    http_req_duration: ['p(95)<1200'],
  },
};

export function setup() {
  const res = http.get(`${BASE_URL}/product/api/public/all`);
  let sampleSlug = null;
  let sampleId = null;
  try {
    const data = JSON.parse(res.body)?.data || [];
    if (data.length > 0) {
      sampleId = data[0].id;
      sampleSlug = data[0].slug;
    }
  } catch {}
  return { sampleId, sampleSlug };
}

export default function (data) {
  const r1 = http.get(`${BASE_URL}/product/api/public/category/tree`);
  check(r1, { 'category tree 200': (r) => r.status === 200 });

  const r2 = http.get(`${BASE_URL}/product/api/public/all`);
  check(r2, { 'catalog all 200': (r) => r.status === 200 });

  if (data.sampleSlug) {
    const r3 = http.get(`${BASE_URL}/product/api/public/slug/${data.sampleSlug}`);
    check(r3, { 'product slug 200': (r) => r.status === 200 });
  }
  sleep(0.5);
}
