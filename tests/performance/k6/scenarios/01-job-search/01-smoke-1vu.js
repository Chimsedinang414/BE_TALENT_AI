/**
 * ============================================================
 * Mã kịch bản   : K6-JOB-01
 * Tên kịch bản  : Smoke Test — Kiểm tra sức khỏe cơ bản (1 VU)
 * SLO Target     : p95 < 1000ms, error rate = 0% (strict, low load)
 * Điều kiện tiên quyết:
 *   - API Gateway đang chạy tại BASE_URL
 *   - Endpoint GET /api/v1/jobs và GET /api/v1/jobs/{id} có thể truy cập
 *   - Không cần authentication (PUBLIC endpoint)
 * Mục tiêu       : Xác minh hệ thống đang hoạt động đúng trước khi
 *                  chạy các bài test load nặng hơn.
 * Chạy           : k6 run 01-smoke-1vu.js
 *                  k6 run --env BASE_URL=http://staging:3000 01-smoke-1vu.js
 * ============================================================
 */

import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { Trend, Rate } from 'k6/metrics';

import { BASE_URL, DEFAULT_PARAMS } from '../../config/env.js';
import { logTestSummary } from '../../helpers/reporter.js';
import keywords from '../../data/keywords.js';

// ---------------------------------------------------------------------------
// Custom Metrics
// ---------------------------------------------------------------------------
const jobListDuration  = new Trend('smoke_job_list_duration',  true);
const jobDetailDuration = new Trend('smoke_job_detail_duration', true);
const errorRate        = new Rate('smoke_error_rate');

// ---------------------------------------------------------------------------
// k6 Test Options
// ---------------------------------------------------------------------------
export const options = {
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  // executor: shared-iterations ensures exactly 10 iterations total across VUs
  scenarios: {
    smoke: {
      executor: 'shared-iterations',
      vus: 1,
      iterations: 10,
      maxDuration: '60s',
    },
  },

  thresholds: {
    // Smoke test: very relaxed thresholds — goal is "does it work?" not performance
    http_req_duration: ['p(95)<1000', 'p(99)<2000'],
    http_req_failed: ['rate<0.001'],    // Zero failures expected at 1 VU
    checks: ['rate>=0.95'],              // High pass rate in smoke test
    smoke_error_rate: ['rate<0.001'],
  },
};

// ---------------------------------------------------------------------------
// Helper: pick a random element from an array
// ---------------------------------------------------------------------------
function randomItem(arr) {
  return arr[Math.floor(Math.random() * arr.length)];
}

// ---------------------------------------------------------------------------
// Default Test Function
// ---------------------------------------------------------------------------
export default function () {
  // ── Group 1: Search all jobs (no filters) ──────────────────────────────
  group('GET /api/v1/jobs — no filter', () => {
    const url = `${BASE_URL}/api/v1/jobs`;
    const params = {
      ...DEFAULT_PARAMS,
      tags: { name: 'job-list-no-filter' },
    };

    const res = http.get(url, params);
    jobListDuration.add(res.timings.duration);

    const passed = check(res, {
      '[smoke] status is 200': (r) => r.status === 200,
      '[smoke] response time < 1000ms': (r) => r.timings.duration < 1000,
      '[smoke] body is JSON': (r) => {
        try { JSON.parse(r.body); return true; } catch (_) { return false; }
      },
      '[smoke] data object exists': (r) => {
        try {
          const body = JSON.parse(r.body);
          return body && body.data !== undefined;
        } catch (_) { return false; }
      },
      '[smoke] data items is array': (r) => {
        try {
          const body = JSON.parse(r.body);
          const list = body && body.data && (body.data.items || body.data.content);
          return Array.isArray(list);
        } catch (_) { return false; }
      },
      '[smoke] totalElements >= 0': (r) => {
        try {
          const body = JSON.parse(r.body);
          return typeof body.data.totalElements === 'number' && body.data.totalElements >= 0;
        } catch (_) { return false; }
      },
    });

    errorRate.add(!passed);

    if (!passed) {
      console.error(`[smoke] Job list failed — status: ${res.status}, body: ${res.body.substring(0, 200)}`);
    }
  });

  sleep(0.3);

  // ── Group 2: Search with keyword "Java" ───────────────────────────────
  group('GET /api/v1/jobs?keyword=Java', () => {
    const url = `${BASE_URL}/api/v1/jobs?keyword=Java&page=0&size=10`;
    const params = {
      ...DEFAULT_PARAMS,
      tags: { name: 'job-list-keyword-java' },
    };

    const res = http.get(url, params);
    jobListDuration.add(res.timings.duration);

    const passed = check(res, {
      '[smoke] keyword search status 200': (r) => r.status === 200,
      '[smoke] keyword search time < 1000ms': (r) => r.timings.duration < 1000,
      '[smoke] keyword response has data': (r) => {
        try {
          const body = JSON.parse(r.body);
          const list = body && body.data && (body.data.items || body.data.content);
          return Array.isArray(list);
        } catch (_) { return false; }
      },
    });

    errorRate.add(!passed);

    // ── Group 3: Fetch job detail for first result (if any) ─────────────
    if (passed) {
      let jobId = null;
      try {
        const body = JSON.parse(res.body);
        const list = body && body.data && (body.data.items || body.data.content);
        if (list && list.length > 0) {
          jobId = list[0].id || list[0].jobPostId;
        }
      } catch (_) {}

      if (jobId) {
        group(`GET /api/v1/jobs/${jobId}`, () => {
          const detailUrl = `${BASE_URL}/api/v1/jobs/${jobId}`;
          const detailParams = {
            ...DEFAULT_PARAMS,
            tags: { name: 'job-detail' },
          };

          const detailRes = http.get(detailUrl, detailParams);
          jobDetailDuration.add(detailRes.timings.duration);

          check(detailRes, {
            '[smoke] job detail status 200': (r) => r.status === 200,
            '[smoke] job detail time < 1000ms': (r) => r.timings.duration < 1000,
            '[smoke] job detail has id': (r) => {
              try {
                const body = JSON.parse(r.body);
                const id = body && body.data && (body.data.jobPostId || body.data.id);
                return id !== undefined && id !== null;
              } catch (_) { return false; }
            },
            '[smoke] job detail id matches': (r) => {
              try {
                const body = JSON.parse(r.body);
                const id = body && body.data && (body.data.jobPostId || body.data.id);
                return String(id) === String(jobId);
              } catch (_) { return false; }
            },
          });
        });
      } else {
        console.warn('[smoke] No jobs returned for keyword=Java — skipping detail check');
      }
    }
  });

  sleep(0.5);

  // ── Group 4: Search with a random mixed keyword ────────────────────────
  group('GET /api/v1/jobs — random mixed keyword', () => {
    const keyword = randomItem(keywords.mixed);
    const url = `${BASE_URL}/api/v1/jobs?keyword=${encodeURIComponent(keyword)}&page=0&size=5`;
    const params = {
      ...DEFAULT_PARAMS,
      tags: { name: 'job-list-mixed-keyword' },
    };

    const res = http.get(url, params);
    jobListDuration.add(res.timings.duration);

    const passed = check(res, {
      '[smoke] mixed keyword status 200': (r) => r.status === 200,
      '[smoke] mixed keyword time < 1000ms': (r) => r.timings.duration < 1000,
      '[smoke] mixed keyword data exists': (r) => {
        try {
          const body = JSON.parse(r.body);
          return body && body.data !== undefined;
        } catch (_) { return false; }
      },
    });

    errorRate.add(!passed);

    if (!passed) {
      console.error(`[smoke] Mixed keyword search failed for "${keyword}" — status: ${res.status}`);
    }
  });

  sleep(0.5);
}

// ---------------------------------------------------------------------------
// Summary Handler
// ---------------------------------------------------------------------------
export function handleSummary(data) {
  return logTestSummary(data, {
    scenarioName: 'K6-JOB-01 — Smoke Test (1 VU)',
    slaP95: 1000,
    slaP99: 2000,
  });
}
