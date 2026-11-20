/**
 * ============================================================
 * Mã kịch bản   : K6-JOB-02
 * Tên kịch bản  : Baseline Load Test — 10 VU trong 3 phút
 * SLO Target     : p95 < 200ms, p99 < 400ms, error rate < 0.5%
 * Điều kiện tiên quyết:
 *   - Hệ thống đã qua smoke test (K6-JOB-01) thành công
 *   - API Gateway đang chạy và có thể xử lý concurrent requests
 *   - Database có ít nhất 100 job records để có kết quả đa dạng
 * Mục tiêu       : Thiết lập đường cơ sở (baseline) hiệu năng ở mức
 *                  tải thấp để so sánh với các bài test cao hơn.
 * Chạy           : k6 run 02-baseline-10vu.js
 *                  k6 run --env BASE_URL=http://staging:3000 02-baseline-10vu.js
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
const searchDuration   = new Trend('baseline_search_duration', true);
const failedSearches   = new Rate('baseline_failed_searches');
const totalSearches    = new Counter('baseline_total_searches');

// ---------------------------------------------------------------------------
// k6 Test Options
// ---------------------------------------------------------------------------
export const options = {
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  stages: [
    { duration: '30s', target: 10 },   // Ramp up to 10 VUs over 30 seconds
    { duration: '3m',  target: 10 },   // Hold 10 VUs for 3 minutes (baseline plateau)
    { duration: '30s', target: 0  },   // Ramp down gracefully
  ],

  thresholds: {
    ...standardThresholds,
    // Additional baseline-specific thresholds
    baseline_search_duration: ['p(95)<200', 'p(99)<400'],
    baseline_failed_searches: ['rate<0.005'],
  },
};

// ---------------------------------------------------------------------------
// Helpers
// ---------------------------------------------------------------------------
function randomItem(arr) {
  return arr[Math.floor(Math.random() * arr.length)];
}

function randomInt(min, max) {
  return Math.floor(Math.random() * (max - min + 1)) + min;
}

/**
 * Build a search URL with a random keyword from the mixed list.
 * Page is always 0 (baseline — no pagination stress).
 */
function buildSearchUrl(baseUrl, keyword) {
  const size = randomItem([5, 10, 20]);
  return `${baseUrl}/api/v1/jobs?keyword=${encodeURIComponent(keyword)}&page=0&size=${size}`;
}

// ---------------------------------------------------------------------------
// Default Test Function
// ---------------------------------------------------------------------------
export default function () {
  const keyword = randomItem(keywords.mixed);
  const url = buildSearchUrl(BASE_URL, keyword);

  const params = {
    ...DEFAULT_PARAMS,
    tags: { name: 'baseline-job-search', keyword: keyword },
  };

  group('Baseline Job Search', () => {
    const res = http.get(url, params);

    searchDuration.add(res.timings.duration);
    totalSearches.add(1);

    const passed = check(res, {
      '[baseline] status is 200': (r) => r.status === 200,
      '[baseline] response time < 500ms': (r) => r.timings.duration < 500,
      '[baseline] body parseable': (r) => {
        try { JSON.parse(r.body); return true; } catch (_) { return false; }
      },
      '[baseline] data exists': (r) => {
        try {
          const body = JSON.parse(r.body);
          return body && body.data !== undefined;
        } catch (_) { return false; }
      },
      '[baseline] items is array': (r) => {
        try {
          const body = JSON.parse(r.body);
          const list = body && body.data && (body.data.items || body.data.content);
          return Array.isArray(list);
        } catch (_) { return false; }
      },
      '[baseline] totalElements >= 0': (r) => {
        try {
          const body = JSON.parse(r.body);
          return typeof body.data.totalElements === 'number';
        } catch (_) { return false; }
      },
      '[baseline] totalPages >= 0': (r) => {
        try {
          const body = JSON.parse(r.body);
          return typeof body.data.totalPages === 'number';
        } catch (_) { return false; }
      },
    });

    failedSearches.add(!passed);

    if (!passed) {
      console.warn(
        `[baseline] Search failed — keyword: "${keyword}", status: ${res.status}, ` +
        `duration: ${res.timings.duration.toFixed(0)}ms`
      );
    } else {
      // Log slow responses to help identify patterns
      if (res.timings.duration > 150) {
        console.info(
          `[baseline] Slow response — keyword: "${keyword}", ` +
          `duration: ${res.timings.duration.toFixed(0)}ms (threshold: 200ms)`
        );
      }
    }
  });

  // Think time: 0.5–1.5s to simulate realistic user pacing
  sleep(0.5 + Math.random());
}

// ---------------------------------------------------------------------------
// Summary Handler
// ---------------------------------------------------------------------------
export function handleSummary(data) {
  return logTestSummary(data, {
    scenarioName: 'K6-JOB-02 — Baseline Load (10 VU × 3 min)',
  });
}
