/**
 * PERF-CV-011: measure the Gateway's per-IP API rate limit separately from
 * application throughput. Run this alone against an isolated test Gateway.
 *
 * Example: k6 run --env BASE_URL=http://localhost:3000 \
 *   --env EXPECTED_RATE_LIMIT_MAX=100 scenarios/02-cv-apply/11-gateway-rate-limit.js
 */

import http from 'k6/http';
import { check } from 'k6';
import { Counter, Rate, Trend } from 'k6/metrics';
import { BASE_URL } from '../../config/env.js';

const expectedLimit = parseInt(__ENV.EXPECTED_RATE_LIMIT_MAX || '100', 10);
const requestCount = parseInt(__ENV.RATE_LIMIT_REQUESTS || String(expectedLimit + 10), 10);
const acceptedCount = new Counter('gateway_rate_limit_accepted_total');
const limitedCount = new Counter('gateway_rate_limit_rejected_429_total');
const unexpectedStatusRate = new Rate('gateway_rate_limit_unexpected_status_rate');
const responseDuration = new Trend('gateway_rate_limit_response_duration', true);
const rateLimitResponse = http.expectedStatuses(200, 429);

export const options = {
  vus: 1,
  iterations: 1,
  maxDuration: '2m',
  thresholds: {
    gateway_rate_limit_accepted_total: ['count>0'],
    gateway_rate_limit_rejected_429_total: ['count>0'],
    gateway_rate_limit_unexpected_status_rate: ['rate==0'],
    'gateway_rate_limit_response_duration{status:200}': ['p(95)<2000'],
    'gateway_rate_limit_response_duration{status:429}': ['p(95)<1000'],
    checks: ['rate>=0.99'],
    http_req_failed: ['rate<0.01'],
  },
  tags: { scenario: 'PERF-CV-011', category: 'gateway-rate-limit' },
};

export function setup() {
  if (!Number.isInteger(expectedLimit) || expectedLimit < 1) {
    throw new Error('EXPECTED_RATE_LIMIT_MAX must be a positive integer');
  }
  if (!Number.isInteger(requestCount) || requestCount <= expectedLimit) {
    throw new Error('RATE_LIMIT_REQUESTS must be greater than EXPECTED_RATE_LIMIT_MAX');
  }
  return { requestCount };
}

export default function (data) {
  let acceptedThisRun = 0;
  let limitedThisRun = 0;
  let unexpectedThisRun = 0;

  for (let i = 0; i < data.requestCount; i += 1) {
    const response = http.get(`${BASE_URL}/api/v1/jobs?page=0&size=1`, {
      headers: { Accept: 'application/json', 'X-Test-Source': 'k6-rate-limit-test' },
      timeout: '10s',
      responseCallback: rateLimitResponse,
      tags: { endpoint: 'gateway_rate_limit_probe' },
    });

    responseDuration.add(response.timings.duration, { status: String(response.status) });

    if (response.status === 200) {
      acceptedCount.add(1);
      acceptedThisRun += 1;
    } else if (response.status === 429) {
      limitedCount.add(1);
      limitedThisRun += 1;
    } else {
      unexpectedThisRun += 1;
    }
    unexpectedStatusRate.add(response.status === 200 || response.status === 429 ? 0 : 1);

    check(response, {
      'Gateway returns 200 or 429': (r) => r.status === 200 || r.status === 429,
      '429 response has TOO_MANY_REQUESTS code': (r) => {
        if (r.status !== 429) return true;
        try {
          return JSON.parse(r.body)?.error?.code === 'TOO_MANY_REQUESTS';
        } catch (_) {
          return false;
        }
      },
    });
  }

  check({ acceptedThisRun, limitedThisRun, unexpectedThisRun }, {
    'accepted count matches configured Gateway quota': (result) => result.acceptedThisRun === expectedLimit,
    'rejected count matches requests over quota': (result) => result.limitedThisRun === data.requestCount - expectedLimit,
    'unexpected status count is zero': (result) => result.unexpectedThisRun === 0,
  });
}

