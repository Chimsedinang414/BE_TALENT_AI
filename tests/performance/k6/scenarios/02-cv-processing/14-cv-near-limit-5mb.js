/**
 * @file 14-cv-near-limit-5mb.js
 * @scenario K6-CV-04 — Boundary: CV Near Size Limit (~4.5 MB)
 * @description Tests system behaviour when uploading CVs that approach
 *              the 5 MB file size limit. Validates that:
 *                1. Files under the limit are accepted (no 400 FILE_TOO_LARGE)
 *                2. Upload latency stays within acceptable bounds for large files
 *                3. AI analysis can process large files correctly
 *
 * File size: ~4.5 MB (safely within the 5 MB limit but close enough to test
 *            boundary behaviour in the multipart parser and storage layer)
 *
 * SLO (relaxed for large files):
 *   - Upload p95 < 3000ms (3s — larger file, more transfer time)
 *   - Error rate < 1%
 *   - FILE_TOO_LARGE (400) must NOT occur for 4.5 MB files
 *
 * Pre-conditions:
 *   - API Gateway configured with file size limit >= 5 MB
 *   - Storage service (S3/MinIO) can handle large binary uploads
 *   - Sufficient network bandwidth between k6 runner and API Gateway
 *
 * Run:
 *   k6 run tests/performance/k6/scenarios/02-cv-processing/14-cv-near-limit-5mb.js
 *
 * Note:
 *   This test generates ~4.5 MB of in-memory data per VU. With 3 VU,
 *   that's ~13.5 MB memory overhead on the k6 runner — acceptable.
 */

import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { Trend, Rate } from 'k6/metrics';
import { BASE_URL, AUTH_EMAIL, AUTH_PASSWORD } from '../../config/env.js';
import { uploadCv, makeLargeSyntheticBytes } from '../../helpers/cv-upload.js';
import { triggerCvAnalysis, pollTaskResult, analysisTotalDuration } from '../../helpers/polling.js';

// Custom metric: track upload time specifically for large files
const largeFileUploadDuration = new Trend('large_file_upload_duration', true);
// Track whether FILE_TOO_LARGE errors occur (they should NOT for 4.5 MB files)
const fileTooLargeErrors = new Rate('file_too_large_errors');

// Pre-generate the large file bytes ONCE per VU (outside default function)
// This avoids regenerating 4.5 MB on every iteration
const LARGE_CV_SIZE_BYTES = 4.5 * 1024 * 1024; // 4.5 MB

// ---------------------------------------------------------------------------
// k6 Test Configuration
// ---------------------------------------------------------------------------
export const options = {
  vus: 3,
  duration: '3m',

  thresholds: {
    // Large file upload — relaxed to 3s
    'http_req_duration{endpoint:cv_upload}': ['p(95)<3000'],
    // Custom large-file-specific metric
    large_file_upload_duration: ['p(95)<3000'],
    // FILE_TOO_LARGE must never occur for 4.5 MB files
    file_too_large_errors: ['rate<0.001'],
    // End-to-end pipeline with large file
    analysis_total_duration: ['p(95)<15000'],
    // Error rate
    http_req_failed: ['rate<0.01'],
  },

  tags: {
    scenario: 'K6-CV-04',
    category: 'cv-processing',
    type: 'boundary',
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
  // Step 2: Upload near-limit CV (~4.5 MB)
  // -------------------------------------------------------------------------
  group('Step 2: Upload Large CV (~4.5 MB)', () => {
    // Generate fresh bytes each iteration with VU-specific seed
    const fileBytes = makeLargeSyntheticBytes(LARGE_CV_SIZE_BYTES, `vu${__VU}-iter${__ITER}`);
    const startTime = Date.now();

    const result = uploadCv(
      BASE_URL,
      token,
      fileBytes,
      `large-cv-vu${__VU}.pdf`,
      'application/pdf'
    );

    const uploadTime = Date.now() - startTime;
    largeFileUploadDuration.add(uploadTime);

    // Track FILE_TOO_LARGE errors — these must NOT happen for 4.5 MB files
    const isTooLargeError =
      result.response.status === 400 &&
      (() => {
        try {
          return JSON.parse(result.response.body).error.code === 'FILE_TOO_LARGE';
        } catch (_) {
          return false;
        }
      })();

    fileTooLargeErrors.add(isTooLargeError ? 1 : 0);

    check(result.response, {
      'Large Upload: status is 201 (not 400 FILE_TOO_LARGE)': (r) => r.status === 201,
      'Large Upload: file NOT rejected': (r) => r.status !== 400,
      'Large Upload: cvId present in response': () => result.cvId !== null,
    });

    if (isTooLargeError) {
      console.error(
        `[K6-CV-04] VU${__VU} — UNEXPECTED FILE_TOO_LARGE error for ~4.5 MB file. ` +
        'Check API Gateway file size limit configuration!'
      );
    }

    cvId = result.cvId;
    console.log(
      `[K6-CV-04] VU${__VU} upload: status=${result.response.status}, ` +
      `size=${(LARGE_CV_SIZE_BYTES / 1024 / 1024).toFixed(2)}MB, time=${uploadTime}ms, cvId=${cvId}`
    );
  });

  if (!cvId) {
    sleep(1);
    return;
  }

  sleep(0.3);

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
    sleep(1);
    return;
  }

  // -------------------------------------------------------------------------
  // Step 4: Poll Result (larger timeout for large file parsing)
  // -------------------------------------------------------------------------
  group('Step 4: Poll Result (large file — allow 20s)', () => {
    const pollResult = pollTaskResult(BASE_URL, token, taskId, {
      maxWaitMs: 20000, // Large files may take longer to parse
      intervalMs: 1000,
      expectedStatus: 'completed',
    });

    check(pollResult, {
      'Poll: completed successfully': (p) => p.success === true,
      'Poll: score valid': (p) =>
        p.result !== null && typeof p.result.score === 'number',
    });

    console.log(
      `[K6-CV-04] VU${__VU} poll: finalStatus=${pollResult.finalStatus}, ` +
      `totalWait=${pollResult.totalWaitMs}ms`
    );
  });

  // Longer think time — large file processing is resource intensive
  sleep(2);
}

// ---------------------------------------------------------------------------
// Summary report
// ---------------------------------------------------------------------------
export function handleSummary(data) {
  const largeDuration = data.metrics.large_file_upload_duration;
  const tooLarge = data.metrics.file_too_large_errors;

  return {
    stdout: [
      '',
      '============================================================',
      '  K6-CV-04 Near-Limit Upload (3 VU / 3 min) — Summary',
      '============================================================',
      `  Large upload p95 : ${largeDuration ? largeDuration.values['p(95)'].toFixed(0) + 'ms' : 'N/A'}  (SLO: <3000ms)`,
      `  FILE_TOO_LARGE   : ${tooLarge ? (tooLarge.values.rate * 100).toFixed(2) + '%' : '0%'}  (expected: 0%)`,
      `  Error rate       : ${data.metrics.http_req_failed ? (data.metrics.http_req_failed.values.rate * 100).toFixed(2) + '%' : 'N/A'}`,
      '============================================================',
      '',
    ].join('\n'),
  };
}
