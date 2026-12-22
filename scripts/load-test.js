import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://app:8080';
const SINGLE_RATE_CHECK = __ENV.MODE === 'throughput' ? false : true;

const accepted202 = new Counter('logscope_k6_accepted_202');
const rateLimited429 = new Counter('logscope_k6_rate_limited_429');
const ingestedEvents = new Counter('logscope_k6_ingested_events');

export const options = {
  scenarios: {
    ingestion_load: {
      executor: 'ramping-vus',
      startVUs: 2,
      stages: [
        { duration: '5s', target: 10 },
        { duration: '15s', target: 20 },
        { duration: '5s', target: 0 },
      ],
    },
  },
  thresholds: {
    http_req_failed: SINGLE_RATE_CHECK ? ['rate<0.99'] : ['rate<0.01'],
    http_req_duration: ['p(95)<250'],
  },
};

export function setup() {
  const email = `k6-${Date.now()}@logscope.local`;
  const password = 'K6LoadTestPassword123!';

  const regRes = http.post(
    `${BASE_URL}/api/v1/auth/register`,
    JSON.stringify({ email, password, fullName: 'k6 Load Runner' }),
    { headers: { 'Content-Type': 'application/json' } },
  );
  check(regRes, { 'register 201': (r) => r.status === 201 });

  const loginRes = http.post(
    `${BASE_URL}/api/v1/auth/login`,
    JSON.stringify({ email, password }),
    { headers: { 'Content-Type': 'application/json' } },
  );
  const token = loginRes.json('accessToken');
  check(loginRes, { 'login 200': (r) => r.status === 200 && Boolean(token) });

  const projRes = http.post(
    `${BASE_URL}/api/v1/projects`,
    JSON.stringify({ name: `k6-bench-${Date.now()}`, description: 'Automated k6 load benchmark' }),
    {
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${token}`,
      },
    },
  );
  const projectId = projRes.json('id');
  check(projRes, { 'project 201': (r) => r.status === 201 && Boolean(projectId) });

  const keyRes = http.post(
    `${BASE_URL}/api/v1/projects/${projectId}/api-keys`,
    JSON.stringify({ name: 'k6-shipper' }),
    {
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${token}`,
      },
    },
  );
  const apiKey = keyRes.json('apiKey');
  check(keyRes, { 'apiKey 201': (r) => r.status === 201 && Boolean(apiKey) });

  return { token, projectId, apiKey };
}

const SERVICES = ['payment-service', 'order-service', 'auth-api', 'inventory-service'];
const LEVELS = ['INFO', 'INFO', 'WARN', 'ERROR'];

export default function (data) {
  const headers = {
    'Content-Type': 'application/json',
    'X-API-Key': data.apiKey,
  };

  if (__ITER % 2 === 0) {
    const res = http.post(
      `${BASE_URL}/api/v1/logs`,
      JSON.stringify({
        level: LEVELS[__ITER % LEVELS.length],
        service: SERVICES[__VU % SERVICES.length],
        message: `k6 single log event vu=${__VU} iter=${__ITER}`,
        traceId: `k6-${__VU}-${__ITER}`,
        metadata: { vu: __VU, iter: __ITER },
      }),
      { headers },
    );

    if (res.status === 202) {
      accepted202.add(1);
      ingestedEvents.add(1);
      check(res, {
        'single 202 has rate-limit headers': (r) =>
          r.headers['X-Ratelimit-Limit'] !== undefined &&
          r.headers['X-Ratelimit-Remaining'] !== undefined,
      });
    } else if (res.status === 429) {
      rateLimited429.add(1);
      check(res, {
        'single 429 has Retry-After': (r) => r.headers['Retry-After'] !== undefined,
      });
    }
  } else {
    const batch = [];
    for (let i = 0; i < 5; i++) {
      batch.push({
        level: LEVELS[(i + __ITER) % LEVELS.length],
        service: SERVICES[(i + __VU) % SERVICES.length],
        message: `k6 batch event vu=${__VU} iter=${__ITER} idx=${i}`,
        traceId: `k6-b-${__VU}-${__ITER}-${i}`,
      });
    }
    const res = http.post(`${BASE_URL}/api/v1/logs/batch`, JSON.stringify(batch), { headers });
    if (res.status === 202) {
      accepted202.add(1);
      ingestedEvents.add(batch.length);
    } else if (res.status === 429) {
      rateLimited429.add(1);
    }
  }

  sleep(0.1);
}
