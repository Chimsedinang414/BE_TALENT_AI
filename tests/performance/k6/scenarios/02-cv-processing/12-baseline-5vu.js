/**
 * @file 12-baseline-5vu.js
 * @scenario K6-CV-02 — Baseline: 5 VU Sustained CV Processing
 * @description Establishes baseline performance metrics for the CV processing
 *              pipeline under a steady, low-concurrency load of 5 virtual users
 *              running continuously for 5 minutes.
 *
 *              Each VU performs the full cycle:
 *                login → upload (~1 KB synthetic CV) → trigger analysis → poll until completed
 *
 * SLO:
 *   - Upload p95 < 1000ms
 *   - Analysis initiation p95 < 500ms
 *   - analysis_total_duration p95 < 8000ms
 *   - Error rate < 1%
 *
 * Pre-conditions:
 *   - API Gateway running at BASE_URL
 *   - Test user account with valid credentials (supports concurrent sessions)
 *   - AI analysis service healthy
 *
 * Run:
 *   k6 run tests/performance/k6/scenarios/02-cv-processing/12-baseline-5vu.js
 *   k6 run --env BASE_URL=http://staging:3000 --env AUTH_EMAIL=perf@test.vn tests/performance/k6/scenarios/02-cv-processing/12-baseline-5vu.js
 */

import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { BASE_URL, AUTH_EMAIL, AUTH_PASSWORD, DEFAULT_SLEEP_MIN } from '../../config/env.js';
import { uploadCv, makeSyntheticPdfBytes } from '../../helpers/cv-upload.js';
import { triggerCvAnalysis, pollTaskResult, analysisTotalDuration } from '../../helpers/polling.js';

// ---------------------------------------------------------------------------
// k6 Test Configuration
// ---------------------------------------------------------------------------
export const options = {
  vus: 5,
  duration: '5m',

  thresholds: {
    // Upload endpoint SLA
    'http_req_duration{endpoint:cv_upload}': ['p(95)<1000'],
    // Analysis trigger SLA
    'http_req_duration{endpoint:analysis_trigger}': ['p(95)<500'],
    // End-to-end analysis completion SLA
    analysis_total_duration: ['p(95)<8000'],
    // Overall error rate
    http_req_failed: ['rate<0.01'],
    // All checks must pass at >=99%
    checks: ['rate>=0.99'],
  },

  tags: {
    scenario: 'K6-CV-02',
    category: 'cv-processing',
    type: 'baseline',
  },
};

// ---------------------------------------------------------------------------
// Main test function
// ---------------------------------------------------------------------------
export default function () {
  let token = null;
  let cvId = null;
  let taskId = null;

  // -------------------------------------------------------------------------
  // Step 1: Authenticate (once per VU per iteration)
  // -------------------------------------------------------------------------
  group('Step 1: Login', () => {
    const loginRes = http.post(
      `${BASE_URL}/api/v1/auth/login`,
      JSON.stringify({ email: AUTH_EMAIL, password: AUTH_PASSWORD }),
      {
        headers: {
          'Content-Type': 'application/json',
          Accept: 'application/json',
          'X-Test-Source': 'k6-performance-test',
        },
        tags: { endpoint: 'auth_login' },
      }
    );

    check(loginRes, {
      'Login: status 200': (r) => r.status === 200,
      'Login: has accessToken': (r) => {
        try {
          return JSON.parse(r.body).data.accessToken !== undefined;
        } catch (_) {
          return false;
        }
      },
    });

    if (loginRes.status === 200) {
      try {
        token = JSON.parse(loginRes.body).data.accessToken;
      } catch (_) {
        console.error(`[K6-CV-02] VU${__VU} failed to parse login response`);
      }
    }
  });

  if (!token) {
    console.error(`[K6-CV-02] VU${__VU} login failed — skipping iteration`);
    return;
  }

  // -------------------------------------------------------------------------
  // Step 2: Upload a small synthetic CV (~1 KB)
  // -------------------------------------------------------------------------
  group('Step 2: Upload CV (~1 KB)', () => {
    // Small payload: ~1 KB to minimize upload time variance
    const fileContent = makeSyntheticPdfBytes(1024, `baseline-vu${__VU}-iter${__ITER}`);
    const result = uploadCv(BASE_URL, token, fileContent, `cv-vu${__VU}.pdf`, 'application/pdf');

    check(result.response, {
      'Upload: status 201': (r) => r.status === 201,
      'Upload: cvId in response': () => result.cvId !== null,
    });

    cvId = result.cvId;
  });

  if (!cvId) {
    console.error(`[K6-CV-02] VU${__VU} upload failed — skipping analysis`);
    sleep(DEFAULT_SLEEP_MIN);
    return;
  }

  sleep(0.2); // Brief pause between upload and trigger

  // -------------------------------------------------------------------------
  // Step 3: Trigger CV Analysis
  // -------------------------------------------------------------------------
  group('Step 3: Trigger Analysis', () => {
    const result = triggerCvAnalysis(BASE_URL, token, cvId);

    check(result.response, {
      'Trigger: status 202': (r) => r.status === 202,
      'Trigger: taskId returned': () => result.taskId !== null,
    });

    taskId = result.taskId;
  });

  if (!taskId) {
    console.error(`[K6-CV-02] VU${__VU} analysis trigger failed — skipping poll`);
    sleep(DEFAULT_SLEEP_MIN);
    return;
  }

  // -------------------------------------------------------------------------
  // Step 4: Poll for result (p95 target: < 8000ms)
  // -------------------------------------------------------------------------
  group('Step 4: Poll for Completion', () => {
    const pollResult = pollTaskResult(BASE_URL, token, taskId, {
      maxWaitMs: 12000, // Allow buffer beyond SLO
      intervalMs: 500,
      expectedStatus: 'completed',
    });

    check(pollResult, {
      'Poll: completed successfully': (p) => p.success === true,
      'Poll: score is a valid number': (p) =>
        p.result !== null &&
        typeof p.result.score === 'number' &&
        p.result.score >= 0 &&
        p.result.score <= 100,
      'Poll: matchedSkills is array': (p) =>
        p.result !== null && Array.isArray(p.result.matchedSkills),
    });
  });

  // Think time between iterations to avoid hammering the service
  sleep(DEFAULT_SLEEP_MIN);
}

// ---------------------------------------------------------------------------
// Summary report
// ---------------------------------------------------------------------------
export function handleSummary(data) {
  const checks = data.metrics.checks || {};
  const duration = data.metrics.analysis_total_duration;
  const p95 = duration ? duration.values['p(95)'] : 'N/A';
  const uploadDur = data.metrics['http_req_duration{endpoint:cv_upload}'];
  const uploadP95 = uploadDur ? uploadDur.values['p(95)'] : 'N/A';

  return {
    stdout: [
      '',
      '============================================================',
      '  K6-CV-02 Baseline (5 VU / 5 min) — Summary',
      '============================================================',
      `  Checks pass rate : ${checks.values ? (checks.values.rate * 100).toFixed(2) : 'N/A'}%`,
      `  Upload p95       : ${typeof uploadP95 === 'number' ? uploadP95.toFixed(0) + 'ms' : uploadP95}  (SLO: <1000ms)`,
      `  Analysis p95     : ${typeof p95 === 'number' ? p95.toFixed(0) + 'ms' : p95}  (SLO: <8000ms)`,
      `  Error rate       : ${data.metrics.http_req_failed ? (data.metrics.http_req_failed.values.rate * 100).toFixed(2) + '%' : 'N/A'}`,
      '============================================================',
      '',
    ].join('\n'),
  };
}
