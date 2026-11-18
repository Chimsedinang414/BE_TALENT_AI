/**
 * @file 11-smoke-single-cv.js
 * @scenario K6-CV-01 — Smoke: Single CV Full Flow
 * @description Minimal smoke test that verifies the entire CV processing pipeline
 *              is reachable and functional: login → upload → trigger analysis → poll result.
 *              Run this FIRST before any load tests to confirm connectivity.
 *
 * SLO (Smoke — relaxed, connectivity only):
 *   - No hard latency thresholds; just verify 0% error rate
 *   - Analysis task must complete within 10 seconds
 *
 * Pre-conditions:
 *   - API Gateway running at BASE_URL (default: http://localhost:3000)
 *   - Test user account exists: AUTH_EMAIL / AUTH_PASSWORD
 *   - AI analysis service is running and healthy
 *   - No specific mock configuration required
 *
 * Run:
 *   k6 run tests/performance/k6/scenarios/02-cv-processing/11-smoke-single-cv.js
 *   k6 run --env BASE_URL=http://staging:3000 tests/performance/k6/scenarios/02-cv-processing/11-smoke-single-cv.js
 */

import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { BASE_URL, AUTH_EMAIL, AUTH_PASSWORD } from '../../config/env.js';
import { uploadCv, makeSyntheticPdfBytes } from '../../helpers/cv-upload.js';
import { triggerCvAnalysis, pollTaskResult } from '../../helpers/polling.js';

// ---------------------------------------------------------------------------
// k6 Test Configuration
// ---------------------------------------------------------------------------
export const options = {
  // 1 VU, runs exactly once — pure smoke test
  vus: 1,
  iterations: 1,

  thresholds: {
    // Smoke: only check that requests don't all fail
    http_req_failed: ['rate<0.05'],
    // Allow generous latency — this is not a performance test
    http_req_duration: ['p(95)<10000'],
    checks: ['rate>=0.95'],
  },

  tags: {
    scenario: 'K6-CV-01',
    category: 'cv-processing',
    type: 'smoke',
  },
};

// ---------------------------------------------------------------------------
// Main test function (default export)
// ---------------------------------------------------------------------------
export default function () {
  let token = null;
  let cvId = null;
  let taskId = null;

  // -------------------------------------------------------------------------
  // Step 1: Authenticate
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

    const loginOk = check(loginRes, {
      'Login: status 200': (r) => r.status === 200,
      'Login: has accessToken': (r) => {
        try {
          const body = JSON.parse(r.body);
          return body && body.data && typeof body.data.accessToken === 'string';
        } catch (_) {
          return false;
        }
      },
    });

    if (loginOk) {
      token = JSON.parse(loginRes.body).data.accessToken;
    }
  });

  if (!token) {
    console.error('[K6-CV-01] Login failed — aborting iteration');
    return;
  }

  // -------------------------------------------------------------------------
  // Step 2: Upload CV (~5 KB text-based synthetic PDF)
  // -------------------------------------------------------------------------
  group('Step 2: Upload CV (small ~5KB)', () => {
    // Generate a tiny synthetic PDF-like payload (~5 KB)
    const fileContent = makeSyntheticPdfBytes(5 * 1024, `smoke-vu${__VU}`);
    const result = uploadCv(BASE_URL, token, fileContent, 'smoke-cv.pdf', 'application/pdf');

    check(result.response, {
      'Upload: status is 201': (r) => r.status === 201,
    });

    if (result.cvId) {
      cvId = result.cvId;
      console.log(`[K6-CV-01] CV uploaded successfully, cvId=${cvId}`);
    } else {
      console.error(`[K6-CV-01] Upload failed: ${result.response.status} — ${result.response.body}`);
    }
  });

  if (!cvId) {
    console.error('[K6-CV-01] CV upload failed — aborting iteration');
    return;
  }

  sleep(0.3);

  // -------------------------------------------------------------------------
  // Step 3: Trigger CV Analysis
  // -------------------------------------------------------------------------
  group('Step 3: Trigger CV Analysis', () => {
    const result = triggerCvAnalysis(BASE_URL, token, cvId);

    check(result.response, {
      'Analysis trigger: status 202': (r) => r.status === 202,
      'Analysis trigger: taskId present': () => result.taskId !== null,
    });

    if (result.taskId) {
      taskId = result.taskId;
      console.log(`[K6-CV-01] Analysis triggered, taskId=${taskId}`);
    } else {
      console.error(`[K6-CV-01] Analysis trigger failed: ${result.response.body}`);
    }
  });

  if (!taskId) {
    console.error('[K6-CV-01] Analysis trigger failed — aborting iteration');
    return;
  }

  // -------------------------------------------------------------------------
  // Step 4: Poll for result (max 10s)
  // -------------------------------------------------------------------------
  group('Step 4: Poll Analysis Result', () => {
    const pollResult = pollTaskResult(BASE_URL, token, taskId, {
      maxWaitMs: 10000,
      intervalMs: 500,
      expectedStatus: 'completed',
    });

    console.log(
      `[K6-CV-01] Final status: ${pollResult.finalStatus}, ` +
      `waited: ${pollResult.totalWaitMs}ms, success: ${pollResult.success}`
    );

    check(pollResult, {
      'Poll: task completed': (p) => p.success === true,
      'Poll: final status is completed': (p) => p.finalStatus === 'completed',
      'Poll: result object present': (p) => p.result !== null,
      'Poll: score >= 0': (p) =>
        p.result !== null &&
        typeof p.result.score === 'number' &&
        p.result.score >= 0,
    });

    if (pollResult.result) {
      console.log(
        `[K6-CV-01] Score=${pollResult.result.score}, ` +
        `matchedSkills=${JSON.stringify(pollResult.result.matchedSkills)}`
      );
    }
  });

  sleep(0.5);
}

// ---------------------------------------------------------------------------
// Summary report
// ---------------------------------------------------------------------------
export function handleSummary(data) {
  const passed = data.metrics.checks && data.metrics.checks.values.passes > 0;
  const failed = data.metrics.checks ? data.metrics.checks.values.fails : 'N/A';

  console.log('\n========================================');
  console.log('  K6-CV-01 Smoke Test Summary');
  console.log('========================================');
  console.log(`  Status  : ${passed && failed === 0 ? '✅ PASSED' : '❌ FAILED'}`);
  console.log(`  Checks  : ${data.metrics.checks ? data.metrics.checks.values.passes : 0} passed / ${failed} failed`);
  console.log('========================================\n');

  return {
    stdout: '\nK6-CV-01 Smoke test completed. Check logs above for details.\n',
  };
}
