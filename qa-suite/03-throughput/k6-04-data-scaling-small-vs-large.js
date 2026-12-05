import http from 'k6/http';
import { check, sleep } from 'k6';

const BASE_URL = __ENV.BASE_URL || 'http://127.0.0.1:8083';

export const options = {
  scenarios: {
    small_payload_probe: {
      executor: 'constant-vus',
      vus: 15,
      duration: '15s',
      exec: 'smallPayload',
    },
    medium_payload_probe: {
      executor: 'constant-vus',
      vus: 15,
      duration: '15s',
      startTime: '16s',
      exec: 'mediumPayload',
    },
    large_payload_probe: {
      executor: 'constant-vus',
      vus: 15,
      duration: '15s',
      startTime: '32s',
      exec: 'largePayload',
    },
  },
};

export function smallPayload() {
  const r = http.get(`${BASE_URL}/actuator/health`, { tags: { scale: 'small' } });
  check(r, { 'health 200': (res) => res.status === 200 });
  sleep(0.2);
}

export function mediumPayload() {
  const r = http.get(`${BASE_URL}/product/api/public/category/tree`, { tags: { scale: 'medium' } });
  check(r, { 'category tree 200': (res) => res.status === 200 });
  sleep(0.2);
}

export function largePayload() {
  const r = http.get(`${BASE_URL}/product/api/public/all`, { tags: { scale: 'large' } });
  check(r, { 'full catalog 200': (res) => res.status === 200 });
  sleep(0.2);
}
