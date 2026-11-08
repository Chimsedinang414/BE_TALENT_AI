/**
 * ============================================================
 * Mã kịch bản   : K6-JOB-03
 * Tên kịch bản  : Target Load Test — 50 VU trong 5 phút (SLA Validation)
 * SLO Target     : p95 < 200ms, p99 < 400ms, error rate < 0.5%
 * Điều kiện tiên quyết:
 *   - Đã qua K6-JOB-01 (smoke) và K6-JOB-02 (baseline) thành công
 *   - Database có đủ dữ liệu job đa dạng (>= 500 records)
 *   - Gateway rate limit: 100 req/60s per IP — chú ý khi chạy nhiều VU
 *     từ cùng một IP; nếu bị rate-limit, dùng nhiều IP hoặc tăng limit.
 * Mục tiêu       : Kiểm tra hiệu năng tại tải mục tiêu (expected production
 *                  peak load). Đây là bài test quyết định SLA có đạt không.
 * Chạy           : k6 run 03-target-load-50vu.js
 *                  k6 run --env BASE_URL=http://staging:3000 03-target-load-50vu.js
 * ============================================================
 */

import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { Trend, Rate, Counter } from 'k6/metrics';

import { BASE_URL, DEFAULT_PARAMS } from '../../config/env.js';
import { standardThresholds } from '../../config/thresholds.js';
import { logTestSummary } from '../../helpers/reporter.js';
import keywords from '../../data/keywords.js';

// ---------------------------------------------------------------------------
// Custom Metrics
// ---------------------------------------------------------------------------
const targetSearchDuration = new Trend('target_search_duration', true);
const targetFailRate       = new Rate('target_failed_rate');
const targetTotalReqs      = new Counter('target_total_requests');

// ---------------------------------------------------------------------------
// k6 Test Options
// ---------------------------------------------------------------------------
export const options = {
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  stages: [
    { duration: '1m',  target: 50 },   // Ramp up to 50 VUs over 1 minute
    { duration: '5m',  target: 50 },   // Hold at 50 VUs for 5 minutes (target plateau)
    { duration: '1m',  target: 0  },   // Ramp down
  ],

  thresholds: {
    // SLA requirements — MUST pass for release gate
    http_req_duration: ['p(95)<200', 'p(99)<400'],
    http_req_failed: ['rate<0.005'],
    http_reqs: ['rate>1'],
    checks: ['rate>=0.99'],

    // Custom metric thresholds
    target_search_duration: ['p(95)<200', 'p(99)<400'],
    target_failed_rate: ['rate<0.005'],
  },
};

// ---------------------------------------------------------------------------
// Helpers
// ---------------------------------------------------------------------------
function randomItem(arr) {
  return arr[Math.floor(Math.random() * arr.length)];
}

/**
 * Build URL using a highResults keyword to ensure the backend
 * does actual search work (not trivially empty-result fast path).
 */
function buildTargetUrl(baseUrl) {
  const keyword = randomItem(keywords.highResults);
  const page    = 0; // target load stays on page 0 — typical user behavior
  const size    = randomItem([10, 20]);
  return {
    url: `${baseUrl}/api/v1/jobs?keyword=${encodeURIComponent(keyword)}&page=${page}&size=${size}`,
    keyword,
  };
}

// ---------------------------------------------------------------------------
// Default Test Function
// ---------------------------------------------------------------------------
export default function () {
  const { url, keyword } = buildTargetUrl(BASE_URL);

  const params = {
    ...DEFAULT_PARAMS,
    tags: { name: 'target-load-search', keyword },
  };

  group('Target Load — Job Search', () => {
    const res = http.get(url, params);

    targetSearchDuration.add(res.timings.duration);
    targetTotalReqs.add(1);

    const passed = check(res, {
      '[target] HTTP 200': (r) => r.status === 200,
      '[target] p95 SLA < 200ms': (r) => r.timings.duration < 200,
      '[target] response body parseable': (r) => {
        try { JSON.parse(r.body); return true; } catch (_) { return false; }
      },
      '[target] data items is array': (r) => {
        try {
          const body = JSON.parse(r.body);
          const list = body && body.data && (body.data.items || body.data.content);
          return Array.isArray(list);
        } catch (_) { return false; }
      },
      '[target] data.totalElements defined': (r) => {
        try {
          const body = JSON.parse(r.body);
          return typeof body.data.totalElements === 'number';
        } catch (_) { return false; }
      },
    });

    targetFailRate.add(!passed);

    if (!passed) {
      console.warn(
        `[target] FAILED — keyword: "${keyword}", ` +
        `status: ${res.status}, duration: ${res.timings.duration.toFixed(0)}ms`
      );
    }

    // SLA warning: flag responses approaching the threshold
    if (res.status === 200 && res.timings.duration > 180) {
      console.info(
        `[target] SLA WARNING — response ${res.timings.duration.toFixed(0)}ms ` +
        `approaching 200ms limit for keyword: "${keyword}"`
      );
    }
  });

  // Realistic think time: 1–2s between searches
  sleep(1 + Math.random());
}

// ---------------------------------------------------------------------------
// Summary Handler
// ---------------------------------------------------------------------------
export function handleSummary(data) {
  return logTestSummary(data, {
    scenarioName: 'K6-JOB-03 — Target Load (50 VU × 5 min) [SLA Gate]',
  });
}
