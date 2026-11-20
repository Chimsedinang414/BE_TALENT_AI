/**
 * ============================================================
 * Mã kịch bản   : K6-JOB-04
 * Tên kịch bản  : Stress / Breakpoint Test — Tìm điểm vỡ hệ thống
 * SLO Target     : Thresholds nới lỏng — MỤC TIÊU là xác định giới hạn
 *                  tải tối đa, không phải enforce SLA.
 *                  Quan sát: ở VU nào p95 vượt 200ms hoặc error rate > 1%?
 * Điều kiện tiên quyết:
 *   - Đã qua K6-JOB-03 (target load) thành công
 *   - Môi trường test KHÔNG phải production
 *   - Đã thông báo cho team infra về bài test này
 *   - Có monitoring/APM sẵn sàng để quan sát (Grafana, Datadog, etc.)
 * Chú ý          : Test này CÓ THỂ làm chậm hoặc crash hệ thống.
 *                  Chạy trong giờ thấp điểm.
 * Chạy           : k6 run 04-stress-breakpoint.js
 *                  k6 run --env BASE_URL=http://staging:3000 04-stress-breakpoint.js
 * ============================================================
 */

import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { Trend, Rate, Counter } from 'k6/metrics';

import { BASE_URL, DEFAULT_PARAMS } from '../../config/env.js';
import { stressThresholds } from '../../config/thresholds.js';
import { logTestSummary } from '../../helpers/reporter.js';
import keywords from '../../data/keywords.js';

// ---------------------------------------------------------------------------
// Custom Metrics
// ---------------------------------------------------------------------------
const stressDuration    = new Trend('stress_search_duration', true);
const stressFailRate    = new Rate('stress_failed_rate');
const stressTotalReqs   = new Counter('stress_total_requests');
// Track when things start breaking
const slaViolations     = new Counter('stress_sla_violations');

// ---------------------------------------------------------------------------
// k6 Test Options
// ---------------------------------------------------------------------------
export const options = {
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  scenarios: {
    stress_breakpoint: {
      executor: 'ramping-vus',
      startVUs: 0,
      stages: [
        { duration: '2m', target: 50  },   // Level 1: target load (should be fine)
        { duration: '2m', target: 100 },   // Level 2: 2× target
        { duration: '2m', target: 150 },   // Level 3: 3× target (likely degradation)
        { duration: '2m', target: 200 },   // Level 4: 4× target (expected breakpoint)
        { duration: '1m', target: 0   },   // Cool down
      ],
      gracefulRampDown: '30s',
    },
  },

  thresholds: {
    // Very relaxed — do NOT stop the test early so we can reach the breakpoint
    http_req_duration: ['p(95)<1000', 'p(99)<2000'],
    http_req_failed: ['rate<0.10'],     // Allow up to 10% error before "system broken"
    checks: ['rate>=0.80'],
    stress_failed_rate: ['rate<0.10'],
  },
};

// ---------------------------------------------------------------------------
// Helpers
// ---------------------------------------------------------------------------
function randomItem(arr) {
  return arr[Math.floor(Math.random() * arr.length)];
}

function getKeywordMix() {
  // Mix of high-result and mixed keywords for realistic stress
  const pool = [...keywords.highResults, ...keywords.mixed];
  return randomItem(pool);
}

// ---------------------------------------------------------------------------
// Default Test Function
// ---------------------------------------------------------------------------
export default function () {
  const keyword = getKeywordMix();
  const url     = `${BASE_URL}/api/v1/jobs?keyword=${encodeURIComponent(keyword)}&page=0&size=10`;

  const params = {
    ...DEFAULT_PARAMS,
    timeout: '10s',   // Longer timeout during stress — don't fail on slow but valid responses
    tags: { name: 'stress-job-search', keyword },
  };

  group('Stress — Job Search', () => {
    const res = http.get(url, params);

    stressDuration.add(res.timings.duration);
    stressTotalReqs.add(1);

    const isOk = check(res, {
      '[stress] HTTP 200': (r) => r.status === 200,
      '[stress] not timeout (< 10000ms)': (r) => r.timings.duration < 10000,
      '[stress] body parseable': (r) => {
        try { JSON.parse(r.body); return true; } catch (_) { return false; }
      },
      '[stress] data exists': (r) => {
        try {
          const body = JSON.parse(r.body);
          return body && body.data !== undefined;
        } catch (_) { return false; }
      },
    });

    stressFailRate.add(!isOk);

    // Track SLA violations separately for breakpoint analysis
    const slaPassed = res.status === 200 && res.timings.duration < 200;
    if (!slaPassed) {
      slaViolations.add(1);
    }

    // Log significant degradation points to help identify the breakpoint
    if (res.status !== 200) {
      console.error(
        `[stress] ERROR — status: ${res.status}, ` +
        `duration: ${res.timings.duration.toFixed(0)}ms, ` +
        `keyword: "${keyword}"`
      );
    } else if (res.timings.duration > 500) {
      console.warn(
        `[stress] SEVERE DEGRADATION — ${res.timings.duration.toFixed(0)}ms ` +
        `for keyword: "${keyword}" (SLA: 200ms)`
      );
    } else if (res.timings.duration > 200) {
      console.info(
        `[stress] SLA BREACH — ${res.timings.duration.toFixed(0)}ms ` +
        `for keyword: "${keyword}"`
      );
    }
  });

  // Shorter think time under stress to simulate real traffic spikes
  sleep(0.3 + Math.random() * 0.5);
}

// ---------------------------------------------------------------------------
// Summary Handler
// ---------------------------------------------------------------------------
export function handleSummary(data) {
  // Extra note about stress test interpretation
  const baseResult = logTestSummary(data, {
    scenarioName: 'K6-JOB-04 — Stress/Breakpoint Test (50→200 VU)',
  });

  const stressNote = `
NOTE: Stress test thresholds are intentionally relaxed (p95<1000ms, errors<10%).
Review the following to determine the actual breakpoint:
  - At what VU level did p95 exceed 200ms?
  - At what VU level did error rate exceed 0.5%?
  - Total SLA violations: see metric 'stress_sla_violations'
Check your APM/monitoring dashboard for resource exhaustion details.
`;

  return {
    stdout: (baseResult.stdout || '') + stressNote,
  };
}
