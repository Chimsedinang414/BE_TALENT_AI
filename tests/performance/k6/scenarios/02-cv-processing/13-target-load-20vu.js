/**
 * @file 13-target-load-20vu.js
 * @scenario K6-CV-03 — Target Load: 20 VU Concurrent CV Processing
 * @description Validates system behaviour at the target production concurrency level
 *              of 20 virtual users simultaneously uploading and analyzing CVs.
 *              Uses a ramp-up / sustain / ramp-down profile.
 *
 * Load profile:
 *   0:00 →  1:00  Ramp up:   0 → 20 VU
 *   1:00 →  6:00  Sustain:   20 VU for 5 minutes
 *   6:00 →  7:00  Ramp down: 20 → 0 VU
 *   Total duration: 7 minutes
 *
 * SLO:
 *   - Upload p95 < 1000ms
 *   - analysis_total_duration p95 < 10000ms
 *   - Error rate < 1%
 *
 * Pre-conditions:
 *   - API Gateway running and healthy
 *   - AI analysis service with sufficient worker capacity for 20 concurrent tasks
 *   - Kafka queue configured and running
 *
 * Run:
 *   k6 run tests/performance/k6/scenarios/02-cv-processing/13-target-load-20vu.js
 */

import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { BASE_URL, AUTH_EMAIL, AUTH_PASSWORD } from '../../config/env.js';
import { uploadCv, makeSyntheticPdfBytes } from '../../helpers/cv-upload.js';
import { triggerCvAnalysis, pollTaskResult, analysisTotalDuration } from '../../helpers/polling.js';

// ---------------------------------------------------------------------------
// k6 Test Configuration
// ---------------------------------------------------------------------------
export const options = {
  stages: [
    { duration: '1m', target: 20 }, // Ramp up to 20 VU
    { duration: '5m', target: 20 }, // Sustain target load
    { duration: '1m', target: 0  }, // Ramp down gracefully
  ],

  thresholds: {
    // CV Upload endpoint: p95 must be under 1 second (SLA)
    'http_req_duration{endpoint:cv_upload}': ['p(95)<1000'],
    // Analysis trigger: fast async dispatch
    'http_req_duration{endpoint:analysis_trigger}': ['p(95)<500'],
    // End-to-end pipeline completion
    analysis_total_duration: ['p(95)<10000'],
    // Global error rate must stay below 1%
    http_req_failed: ['rate<0.01'],
    // 99% of k6 checks must pass
    checks: ['rate>=0.99'],
  },

  tags: {
    scenario: 'K6-CV-03',
    category: 'cv-processing',
    type: 'target-load',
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
  // Step 1: Login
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
    });

    if (loginRes.status === 200) {
      try {
        token = JSON.parse(loginRes.body).data.accessToken;
      } catch (_) {}
    }
  });

  if (!token) return;

  // -------------------------------------------------------------------------
  // Step 2: Upload CV (small ~2 KB to focus on concurrency, not transfer time)
  // -------------------------------------------------------------------------
  group('Step 2: Upload CV', () => {
    const fileContent = makeSyntheticPdfBytes(2 * 1024, `load-vu${__VU}-iter${__ITER}`);
    const result = uploadCv(BASE_URL, token, fileContent, `cv-vu${__VU}.pdf`, 'application/pdf');

    check(result.response, {
      'Upload: status 201': (r) => r.status === 201,
      'Upload: cvId present': () => result.cvId !== null,
    });

    cvId = result.cvId;
  });

  if (!cvId) {
    sleep(0.5);
    return;
  }

  sleep(0.2);

  // -------------------------------------------------------------------------
  // Step 3: Trigger Analysis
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
    sleep(0.5);
    return;
  }

  // -------------------------------------------------------------------------
  // Step 4: Poll for Completion (max 15s — wider window at target load)
  // -------------------------------------------------------------------------
  group('Step 4: Poll Result', () => {
    const pollResult = pollTaskResult(BASE_URL, token, taskId, {
      maxWaitMs: 15000,
      intervalMs: 500,
      expectedStatus: 'completed',
    });

    check(pollResult, {
      'Poll: completed successfully': (p) => p.success === true,
      'Poll: score is valid': (p) =>
        p.result !== null &&
        typeof p.result.score === 'number' &&
        p.result.score >= 0,
    });
  });

  // Think time: simulate realistic user wait between submissions
  sleep(1);
}

// ---------------------------------------------------------------------------
// Summary report
// ---------------------------------------------------------------------------
export function handleSummary(data) {
  const analysisMetric = data.metrics.analysis_total_duration;
  const uploadMetric = data.metrics['http_req_duration{endpoint:cv_upload}'];

  return {
    stdout: [
      '',
      '============================================================',
      '  K6-CV-03 Target Load (20 VU / 7 min) — Summary',
      '============================================================',
      `  Checks        : ${data.metrics.checks ? (data.metrics.checks.values.rate * 100).toFixed(2) + '%' : 'N/A'}`,
      `  Upload p95    : ${uploadMetric ? uploadMetric.values['p(95)'].toFixed(0) + 'ms' : 'N/A'}  (SLO: <1000ms)`,
      `  Analysis p95  : ${analysisMetric ? analysisMetric.values['p(95)'].toFixed(0) + 'ms' : 'N/A'}  (SLO: <10000ms)`,
      `  Error rate    : ${data.metrics.http_req_failed ? (data.metrics.http_req_failed.values.rate * 100).toFixed(2) + '%' : 'N/A'}  (SLO: <1%)`,
      '============================================================',
      '',
    ].join('\n'),
  };
}
