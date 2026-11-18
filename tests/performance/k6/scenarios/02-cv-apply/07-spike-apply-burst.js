/**
 * ============================================================
 * Mã kịch bản   : PERF-CV-007
 * Tên kịch bản  : Hiệu năng - Spike đột ngột gửi đơn và tải tệp (Burst Traffic)
 * Độ ưu tiên    : P1 (NFR-CV-BURST)
 * Người phụ trách: Nguyễn Anh Quân
 * Quy trình     :
 *   1. Duy trì 5 VU trong 2 phút
 *   2. Đột ngột tăng burst lên 50 VU nộp đơn đồng thời trong 15s
 *   3. Giữ 2 phút rồi hạ về 5 VU
 *   4. Duy trì 3 phút kiểm tra hệ thống hồi phục về p95 < 2000ms
 * Kỳ vọng       : Hệ thống không crash; HTTP 5xx = 0%; nếu rate limit trả 429 chuẩn;
 *                 sau spike hồi phục về p95 < 2000ms; không thất lạc đơn.
 * Môi trường   : Staging / VPS / Local
 * Chạy          : k6 run scenarios/02-cv-apply/07-spike-apply-burst.js
 * ============================================================
 */

import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { Trend, Rate, Counter } from 'k6/metrics';

import { BASE_URL, AUTH_EMAIL, AUTH_PASSWORD, TEST_JOB_ID, getCandidateCredentials } from '../../config/env.js';
import { ensureUserAndGetToken } from '../../helpers/auth.js';
import { uploadCv, makeSyntheticPdfBytes } from '../../helpers/cv-upload.js';
import { submitApplication, fetchAvailableJobs } from '../../helpers/application.js';
import { cvApplyBurstThresholds } from '../../config/thresholds.js';
import { logTestSummary } from '../../helpers/reporter.js';

// Custom metrics
const spikeUploadDuration = new Trend('cv_spike_upload_duration', true);
const spikeApplyDuration = new Trend('cv_spike_apply_duration', true);
const serverErrorCount = new Counter('cv_spike_http_5xx_errors');
const rateLimitCount = new Counter('cv_spike_http_429_rate_limits');
const submittedAppsCount = new Counter('cv_spike_submitted_apps_total');
const successfulAppsCount = new Counter('cv_spike_successful_apps_total');

// Khởi tạo tệp CV 100KB tại Init Context (0ms overhead trong iteration)
const PRELOADED_CV_100KB = makeSyntheticPdfBytes(100 * 1024, 'burst_100kb');

export const options = {
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  stages: [
    { duration: '15s', target: 5 },  // 1. Ramp nhanh lên 5 VU
    { duration: '2m', target: 5 },   // 2. Giữ ổn định 5 VU nền
    { duration: '10s', target: 50 }, // 3. Burst đột ngột lên 50 VU trong 10s
    { duration: '2m', target: 50 },  // 4. Giữ 2 phút tại đỉnh áp lực 50 VU
    { duration: '10s', target: 5 },  // 5. Hạ nhanh về 5 VU
    { duration: '3m', target: 5 },   // 6. Pha hồi phục (Recovery) trong 3 phút (SLA: p95 < 2000ms)
  ],

  thresholds: {
    ...cvApplyBurstThresholds,
    // Tuyệt đối không có lỗi sập hệ thống 5xx
    cv_spike_http_5xx_errors: ['count==0'],
    http_req_failed: ['rate<0.02'],
    'http_req_duration{phase:recovery}': ['p(95)<2000'],
    'http_reqs{endpoint:cv_upload}': ['count>10'],
    'http_reqs{endpoint:application_submit}': ['count>10'],
    http_reqs: ['count>20'],
  },

  tags: {
    scenario: 'PERF-CV-007',
    category: 'cv-apply',
    type: 'spike-burst',
  },
};

export function setup() {
  if (!AUTH_EMAIL || !AUTH_PASSWORD) {
    throw new Error('[FAIL-FAST] Thiếu cấu hình AUTH_EMAIL hoặc AUTH_PASSWORD! Vui lòng kiểm tra config/env.js');
  }

  const primaryToken = ensureUserAndGetToken(BASE_URL, AUTH_EMAIL, AUTH_PASSWORD, 'Perf Candidate Primary');
  if (!primaryToken) {
    throw new Error(`[FAIL-FAST] Không thể lấy Access Token cho tài khoản ${AUTH_EMAIL} tại ${BASE_URL}/api/v1/auth/login. Vui lòng kiểm tra server!`);
  }

  let availableJobs = [];
  if (TEST_JOB_ID) {
    availableJobs = [TEST_JOB_ID];
  } else if (primaryToken) {
    availableJobs = fetchAvailableJobs(BASE_URL, primaryToken, 30);
  }
  return { primaryToken, availableJobs, testStart: Date.now() };
}

export default function (data) {
  try {
    const token = data && data.primaryToken;

    if (!token) {
      sleep(1);
      return;
    }

    // Xác định pha kiểm thử: baseline, spike, hay recovery (đáp ứng tiêu chí đo SLA hồi phục riêng biệt)
    const elapsedSec = (Date.now() - (data.testStart || Date.now())) / 1000;
    const isRecovery = elapsedSec >= 275; // Bắt đầu từ 4m35s trở đi
    const currentPhase = isRecovery ? 'recovery' : (elapsedSec >= 135 && elapsedSec <= 265 ? 'spike' : 'baseline');

    // Upload CV (tệp nhẹ ~100KB đã nạp sẵn tại Init Context, 0ms overhead)
    const filename = `spike_vu${__VU}_${__ITER}_${Date.now()}.pdf`;

    let uploadedCvId = null;

    group('Spike: Upload CV', () => {
      const start = Date.now();
      const res = uploadCv(BASE_URL, token, PRELOADED_CV_100KB, filename, 'application/pdf', { allowRateLimit: true });
      spikeUploadDuration.add(Date.now() - start, { phase: currentPhase });

      if (res.response.status >= 500) {
        serverErrorCount.add(1);
      }
      if (res.response.status === 429) {
        rateLimitCount.add(1);
      }

      const ok = check(res.response, {
        '[PERF-CV-007] Upload not 5xx': (r) => r.status < 500,
        '[PERF-CV-007] Upload 201 or 429 (rate limit)': (r) => r.status === 201 || r.status === 429,
      });

      if (ok && res.cvId) {
        uploadedCvId = res.cvId;
      }
    });

    if (!uploadedCvId) {
      sleep(1);
      return;
    }

    // Submit application under burst traffic
    const jobs = (data && data.availableJobs) || [];
    const targetJobId = jobs.length > 0 ? jobs[(__ITER + __VU) % jobs.length] : '00000000-0000-0000-0000-000000000001';

    submittedAppsCount.add(1);

    group('Spike: Submit Application', () => {
      const start = Date.now();
      const applyRes = submitApplication(
        BASE_URL,
        token,
        targetJobId,
        uploadedCvId,
        `PERF-CV-007 Burst apply VU ${__VU}`
      );
      spikeApplyDuration.add(Date.now() - start, { phase: currentPhase });

      if (applyRes.status >= 500) {
        serverErrorCount.add(1);
      }
      if (applyRes.status === 429) {
        rateLimitCount.add(1);
      }
      if (applyRes.isSuccess) {
        successfulAppsCount.add(1);
      }

      check(applyRes.response, {
        '[PERF-CV-007] Apply not 5xx': (r) => r.status < 500,
        '[PERF-CV-007] Apply handled cleanly (201/409/429)': (r) =>
          r.status === 201 || r.status === 409 || r.status === 429,
      });
    });

    sleep(1);
  } catch (err) {
    console.error(`[PERF-CV-007 CRITICAL EXCEPTION] VU ${__VU} iter ${__ITER} crashed:`, err);
    serverErrorCount.add(1);
    sleep(1);
  }
}

export function handleSummary(data) {
  return logTestSummary(data, {
    scenarioName: 'PERF-CV-007 — Spike đột ngột gửi đơn và tải tệp (Burst 50 VU)',
    slaP95: 2000,
    slaP99: 3500,
    slaError: 0.02,
  });
}

