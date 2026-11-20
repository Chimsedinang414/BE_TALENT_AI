/**
 * ============================================================
 * Mã kịch bản   : K6-JOB-05
 * Tên kịch bản  : Spike Test — Mô phỏng tải đột biến (Traffic Spike)
 * SLO Target     : p95 < 500ms (đỉnh spike), sau spike p95 phải hồi về
 *                  < 200ms trong 2 phút (recovery validation)
 *                  Error rate < 2% trong suốt bài test
 * Điều kiện tiên quyết:
 *   - Đã qua K6-JOB-02 (baseline) thành công
 *   - Môi trường test KHÔNG phải production
 *   - Auto-scaling (nếu có) sẵn sàng hoạt động
 * Mục tiêu       : Kiểm tra khả năng chịu tải đột biến (ví dụ: sau khi
 *                  đăng bài trên mạng xã hội, flash sale, breaking news)
 *                  và quan trọng hơn là khả năng PHỤC HỒI sau spike.
 * Chạy           : k6 run 05-spike.js
 *                  k6 run --env BASE_URL=http://staging:3000 05-spike.js
 * ============================================================
 */

import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { Trend, Rate, Counter } from 'k6/metrics';

import { BASE_URL, DEFAULT_PARAMS } from '../../config/env.js';
import { spikeThresholds } from '../../config/thresholds.js';
import { logTestSummary } from '../../helpers/reporter.js';
import keywords from '../../data/keywords.js';

// ---------------------------------------------------------------------------
// Custom Metrics
// ---------------------------------------------------------------------------
const spikeDuration     = new Trend('spike_search_duration', true);
const spikeFailRate     = new Rate('spike_failed_rate');
const spikeReqs         = new Counter('spike_total_requests');

// ---------------------------------------------------------------------------
// k6 Test Options
// ---------------------------------------------------------------------------
export const options = {
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  stages: [
    // Phase 1: Warm-up — steady baseline
    { duration: '10s', target: 5   },
    // Phase 2: SPIKE! — sudden 30× increase
    { duration: '10s', target: 150 },
    // Phase 3: Sustain spike — verify system holds (not just survives brief spike)
    { duration: '2m',  target: 150 },
    // Phase 4: Ramp down — back to low load
    { duration: '30s', target: 5   },
    // Phase 5: Recovery observation — does p95 return to < 200ms?
    { duration: '2m',  target: 5   },
  ],

  thresholds: {
    // Spike peak: allow up to 500ms p95 (3× SLA)
    http_req_duration: ['p(95)<500', 'p(99)<1000'],
    // Allow slightly higher error rate during spike
    http_req_failed: ['rate<0.02'],
    http_reqs: ['rate>1'],
    checks: ['rate>=0.95'],

    // Custom metric thresholds
    spike_search_duration: ['p(95)<500'],
    spike_failed_rate: ['rate<0.02'],
  },
};

// ---------------------------------------------------------------------------
// Helpers
// ---------------------------------------------------------------------------
function randomItem(arr) {
  return arr[Math.floor(Math.random() * arr.length)];
}

/**
 * Determine which test phase we are in based on elapsed time.
 * Helps with contextual logging.
 * @param {number} elapsed - Seconds elapsed since test start
 */
function getPhaseLabel(elapsed) {
  if (elapsed < 10)  return 'warmup';
  if (elapsed < 20)  return 'spike-ramp';
  if (elapsed < 140) return 'spike-plateau';
  if (elapsed < 170) return 'ramp-down';
  return 'recovery';
}

// Test start time — approximate using global __VU and __ITER for phase detection
let _testStartMs = 0;

// ---------------------------------------------------------------------------
// Setup
// ---------------------------------------------------------------------------
export function setup() {
  _testStartMs = Date.now();
  console.info('[spike] Test started — monitoring for spike response and recovery...');
  return { startMs: _testStartMs };
}

// ---------------------------------------------------------------------------
// Default Test Function
// ---------------------------------------------------------------------------
export default function (ctx) {
  const keyword = randomItem([...keywords.highResults, ...keywords.mixed]);
  const url     = `${BASE_URL}/api/v1/jobs?keyword=${encodeURIComponent(keyword)}&page=0&size=10`;

  const params = {
    ...DEFAULT_PARAMS,
    timeout: '15s',   // Allow longer timeout — spike may cause queuing
    tags: { name: 'spike-job-search', keyword },
  };

  const startMs = ctx ? ctx.startMs : Date.now();
  const elapsedSec = (Date.now() - startMs) / 1000;
  const phase = getPhaseLabel(elapsedSec);

  group(`Spike Test [${phase}]`, () => {
    const res = http.get(url, params);

    spikeDuration.add(res.timings.duration);
    spikeReqs.add(1);

    const passed = check(res, {
      '[spike] HTTP 200': (r) => r.status === 200,
      '[spike] no timeout': (r) => r.timings.duration < 15000,
      '[spike] body parseable': (r) => {
        try { JSON.parse(r.body); return true; } catch (_) { return false; }
      },
      '[spike] data exists': (r) => {
        try {
          const body = JSON.parse(r.body);
          const list = body && body.data && (body.data.items || body.data.content);
          return Array.isArray(list);
        } catch (_) { return false; }
      },
    });

    // Recovery check: during recovery phase, we expect SLA compliance
    if (phase === 'recovery') {
      check(res, {
        '[spike] RECOVERY: p95 target < 200ms': (r) => r.timings.duration < 200,
      });

      if (res.status === 200 && res.timings.duration > 200) {
        console.warn(
          `[spike] RECOVERY SLOW — ${res.timings.duration.toFixed(0)}ms in recovery phase ` +
          `(expected < 200ms). System may not have fully recovered.`
        );
      }
    }

    spikeFailRate.add(!passed);

    // Log failures and slow responses with phase context
    if (!passed) {
      console.error(`[spike][${phase}] FAILED — status: ${res.status}, duration: ${res.timings.duration.toFixed(0)}ms`);
    } else if (res.timings.duration > 400) {
      console.warn(`[spike][${phase}] SLOW — ${res.timings.duration.toFixed(0)}ms`);
    }
  });

  // No think time during spike plateau to maximize realistic concurrent pressure
  // Minimal sleep during all phases
  sleep(0.1 + Math.random() * 0.3);
}

// ---------------------------------------------------------------------------
// Summary Handler
// ---------------------------------------------------------------------------
export function handleSummary(data) {
  const baseResult = logTestSummary(data, {
    scenarioName: 'K6-JOB-05 — Spike Test (5→150→5 VU)',
  });

  const spikeNote = `
SPIKE TEST INTERPRETATION GUIDE:
  Phase Durations:
    00:00–00:10  Warm-up      (5 VU)   — Baseline reference
    00:10–00:20  Spike Ramp   (→150 VU) — Rapid increase
    00:20–02:20  Spike Peak   (150 VU)  — Sustained spike
    02:20–02:50  Ramp Down    (→5 VU)  — Load reduction
    02:50–04:50  Recovery     (5 VU)   — MUST recover to < 200ms p95

Key Questions:
  1. Did p95 exceed 500ms during the spike peak?         → Check spike_search_duration
  2. Did error rate exceed 2% during spike?              → Check spike_failed_rate
  3. Did recovery phase return to < 200ms p95 within 2m? → Check [spike] RECOVERY checks
  4. Were there any connection refused / timeout errors?  → Check http_req_failed
`;

  return {
    stdout: (baseResult.stdout || '') + spikeNote,
  };
}
