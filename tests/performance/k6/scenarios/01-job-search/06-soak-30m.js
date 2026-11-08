/**
 * ============================================================
 * Mã kịch bản   : K6-JOB-06
 * Tên kịch bản  : Soak Test (Endurance) — 30 VU trong 30 phút
 * SLO Target     : p95 < 300ms, p99 < 600ms, error rate < 1%
 *                  (nới lỏng so với SLA vì chạy dài — phát hiện
 *                   memory leak và connection leak, không phải đỉnh tải)
 * Điều kiện tiên quyết:
 *   - Đã qua K6-JOB-03 (target load) thành công
 *   - Môi trường test có đủ tài nguyên cho 30 phút chạy liên tục
 *   - APM/monitoring theo dõi heap memory, DB connections, GC metrics
 *   - Chạy trong giờ thấp điểm (ví dụ: ban đêm)
 * Mục tiêu       : Phát hiện memory leak, connection pool exhaustion,
 *                  thread leak, và hiệu năng suy giảm theo thời gian.
 * Chú ý          : Tổng thời gian test: ~30 phút (2m ramp + 26m hold + 2m down)
 * Chạy           : k6 run 06-soak-30m.js
 *                  k6 run --env BASE_URL=http://staging:3000 06-soak-30m.js
 * ============================================================
 */

import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { Trend, Rate, Counter, Gauge } from 'k6/metrics';

import { BASE_URL, DEFAULT_PARAMS } from '../../config/env.js';
import { soakThresholds } from '../../config/thresholds.js';
import { logTestSummary } from '../../helpers/reporter.js';
import keywords from '../../data/keywords.js';

// ---------------------------------------------------------------------------
// Custom Metrics
// ---------------------------------------------------------------------------
const soakDuration      = new Trend('soak_search_duration', true);
const soakFailRate      = new Rate('soak_failed_rate');
const soakTotalReqs     = new Counter('soak_total_requests');
// Track the most recent response time to watch for gradual degradation
const soakLatestLatency = new Gauge('soak_latest_latency_ms');

// ---------------------------------------------------------------------------
// k6 Test Options
// ---------------------------------------------------------------------------
export const options = {
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  stages: [
    { duration: '2m',  target: 30 },   // Ramp up to 30 VUs
    { duration: '26m', target: 30 },   // Hold 30 VUs for 26 minutes (soak plateau)
    { duration: '2m',  target: 0  },   // Ramp down
  ],

  // Use soak-specific thresholds (slightly relaxed for endurance)
  thresholds: {
    ...soakThresholds,
    soak_search_duration: ['p(95)<300', 'p(99)<600'],
    soak_failed_rate: ['rate<0.01'],
  },
};

// ---------------------------------------------------------------------------
// Helpers
// ---------------------------------------------------------------------------
function randomItem(arr) {
  return arr[Math.floor(Math.random() * arr.length)];
}

/**
 * Rotate through different query patterns to exercise varied code paths.
 * This helps expose bugs that only appear with specific input patterns.
 */
function buildSoakUrl(baseUrl, iterIndex) {
  const pattern = iterIndex % 5;

  switch (pattern) {
    case 0: {
      // Simple keyword search
      const kw = randomItem(keywords.highResults);
      return `${baseUrl}/api/v1/jobs?keyword=${encodeURIComponent(kw)}&page=0&size=10`;
    }
    case 1: {
      // Mixed keyword + pagination
      const kw = randomItem(keywords.mixed);
      return `${baseUrl}/api/v1/jobs?keyword=${encodeURIComponent(kw)}&page=1&size=20`;
    }
    case 2: {
      // No keyword — browse all jobs
      return `${baseUrl}/api/v1/jobs?page=0&size=10`;
    }
    case 3: {
      // Keyword only, large page size
      const kw = randomItem(keywords.highResults);
      return `${baseUrl}/api/v1/jobs?keyword=${encodeURIComponent(kw)}&page=0&size=50`;
    }
    case 4:
    default: {
      // No results expected (exercises the empty-result code path)
      const kw = randomItem(keywords.noResults);
      return `${baseUrl}/api/v1/jobs?keyword=${encodeURIComponent(kw)}&page=0&size=10`;
    }
  }
}

// ---------------------------------------------------------------------------
// Default Test Function
// ---------------------------------------------------------------------------
export default function () {
  // __ITER is 0-indexed per VU; use it to rotate URL patterns
  const iterIndex = typeof __ITER !== 'undefined' ? __ITER : Math.floor(Math.random() * 5);
  const url = buildSoakUrl(BASE_URL, iterIndex);

  const params = {
    ...DEFAULT_PARAMS,
    timeout: '30s',   // Extended timeout for soak — handle occasional slow responses
    tags: { name: 'soak-job-search' },
  };

  group('Soak — Job Search', () => {
    const res = http.get(url, params);

    soakDuration.add(res.timings.duration);
    soakTotalReqs.add(1);
    soakLatestLatency.add(res.timings.duration);

    const passed = check(res, {
      '[soak] HTTP 200': (r) => r.status === 200,
      '[soak] response < 300ms (soak SLA)': (r) => r.timings.duration < 300,
      '[soak] body parseable': (r) => {
        try { JSON.parse(r.body); return true; } catch (_) { return false; }
      },
      '[soak] data items exists': (r) => {
        try {
          const body = JSON.parse(r.body);
          const list = body && body.data && (body.data.items || body.data.content);
          return Array.isArray(list);
        } catch (_) { return false; }
      },
    });

    soakFailRate.add(!passed);

    if (!passed) {
      // Log failures during soak — could indicate resource exhaustion
      console.error(
        `[soak] REQUEST FAILED — status: ${res.status}, ` +
        `duration: ${res.timings.duration.toFixed(0)}ms, ` +
        `url: ${url}, ` +
        `body: ${res.body ? res.body.substring(0, 100) : 'empty'}`
      );
    }

    // Log severe slowdowns — may indicate memory pressure or GC pause
    if (res.status === 200 && res.timings.duration > 500) {
      console.warn(
        `[soak] SEVERE SLOWDOWN — ${res.timings.duration.toFixed(0)}ms ` +
        `(soak SLA: 300ms). Possible GC pause or resource exhaustion.`
      );
    }
  });

  // sleep(1) keeps request rate moderate — soak is about duration not raw RPS
  sleep(1);
}

// ---------------------------------------------------------------------------
// Summary Handler
// ---------------------------------------------------------------------------
export function handleSummary(data) {
  const baseResult = logTestSummary(data, {
    scenarioName: 'K6-JOB-06 — Soak Test (30 VU × 30 min)',
  });

  const soakNote = `
SOAK TEST — ANALYSIS CHECKLIST:
  1. MEMORY LEAK: Did heap memory grow steadily over 30 minutes without returning?
     → Check APM memory graphs. Expected: stable heap after initial warm-up.

  2. CONNECTION LEAK: Did DB connection pool approach max over time?
     → Check 'active connections' in DB monitoring. Expected: < 80% of pool.

  3. PERFORMANCE DEGRADATION: Compare p95 at t=5m vs t=25m.
     → Expected: stable or slightly lower (JIT warmup). Red flag: > 20% increase.

  4. GC PRESSURE: Were there periodic latency spikes (>500ms) with recovery?
     → Expected: < 5 GC-related spikes. Red flag: frequent or non-recovering spikes.

  5. ERROR PATTERN: Did errors cluster at a specific time window?
     → Red flag: errors starting at t=15m+ may indicate slow resource leak.

Soak SLA Thresholds: p95 < 300ms, p99 < 600ms, error rate < 1%
(Relaxed from production SLA to allow for minor GC/pool events)
`;

  return {
    stdout: (baseResult.stdout || '') + soakNote,
  };
}
