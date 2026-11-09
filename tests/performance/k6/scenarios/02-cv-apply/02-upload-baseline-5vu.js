/**
 * ============================================================
 * Mã kịch bản   : PERF-CV-002
 * Tên kịch bản  : Hiệu năng - Tải lên CV & Gửi đơn — Baseline 5 VU
 * Độ ưu tiên    : P1 (NFR-CV-UPLOAD)
 * Người phụ trách: Nguyễn Anh Quân
 * Quy trình     :
 *   1. Ramp-up 5 VU trong 30s
 *   2. Mỗi VU dùng tài khoản ứng viên độc lập tải lên CV 1MB và nộp đơn đồng thời
 *   3. Duy trì 5 phút với think time 2s
 *   4. Đo RPS, response time, lỗi
 * Kỳ vọng       : Tỷ lệ lỗi http_req_failed=0.00%; p95 < 2000ms; không timeout;
 *                 100% đơn ứng tuyển và tệp đính kèm được lưu đủ, không trùng lặp.
 * Môi trường   : Staging / VPS / Local
 * Chạy          : k6 run scenarios/02-cv-apply/02-upload-baseline-5vu.js
 * ============================================================
 */

import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { Trend, Rate, Counter } from 'k6/metrics';

import { BASE_URL, TEST_JOB_ID, getCandidateCredentials } from '../../config/env.js';
import { ensureUserAndGetToken } from '../../helpers/auth.js';
import { uploadCv, makeLargeSyntheticBytes } from '../../helpers/cv-upload.js';
import { submitApplication, fetchAvailableJobs } from '../../helpers/application.js';
import { cvApplyBaselineThresholds } from '../../config/thresholds.js';
import { logTestSummary } from '../../helpers/reporter.js';

// Custom metrics
const uploadDuration = new Trend('cv_baseline_upload_duration', true);
const applyDuration = new Trend('cv_baseline_apply_duration', true);
const baselineErrorRate = new Rate('cv_baseline_error_rate');
const successfulApplications = new Counter('cv_baseline_successful_apps');

export const options = {
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  stages: [
    { duration: '30s', target: 5 }, // 1. Ramp-up 5 VU trong 30s
    { duration: '5m', target: 5 },  // 2. Duy trì 5 phút với think time 2s
    { duration: '30s', target: 0 }, // 3. Ramp-down
  ],

  thresholds: {
    ...cvApplyBaselineThresholds,
    cv_baseline_upload_duration: ['p(95)<2000'],
    cv_baseline_apply_duration: ['p(95)<2000'],
    cv_baseline_error_rate: ['rate<0.001'],
  },

  tags: {
    scenario: 'PERF-CV-002',
    category: 'cv-apply',
    type: 'baseline',
  },
};

export function setup() {
  const adminCreds = getCandidateCredentials(1);
  const token = ensureUserAndGetToken(BASE_URL, adminCreds.email, adminCreds.password, adminCreds.displayName);
  let availableJobs = [];
  if (TEST_JOB_ID) {
    availableJobs = [TEST_JOB_ID];
  } else {
    availableJobs = fetchAvailableJobs(BASE_URL, token, 10);
  }
  return { availableJobs };
}

export default function (data) {
  // Mỗi VU lấy một tài khoản ứng viên độc lập
  const vuIndex = __VU;
  const creds = getCandidateCredentials(vuIndex);
  const token = ensureUserAndGetToken(BASE_URL, creds.email, creds.password, creds.displayName);

  if (!token) {
    baselineErrorRate.add(1);
    console.error(`[PERF-CV-002] VU ${__VU} authentication failed.`);
    sleep(2);
    return;
  }

  // 1. Tải lên tệp CV chuẩn 1MB
  const targetSize = 1024 * 1024; // 1MB
  const filename = `baseline_vu${__VU}_iter${__ITER}_${Date.now()}.pdf`;
  const fileBytes = makeLargeSyntheticBytes(targetSize, `vu_${__VU}_${__ITER}`);

  let uploadedCvId = null;
  group('Upload 1MB CV', () => {
    const startTime = Date.now();
    const res = uploadCv(BASE_URL, token, fileBytes, filename, 'application/pdf');
    uploadDuration.add(Date.now() - startTime);

    const ok = check(res.response, {
      '[PERF-CV-002] Upload status is 201': (r) => r.status === 201,
      '[PERF-CV-002] Upload p95 < 2000ms': (r) => r.timings.duration < 2000,
      '[PERF-CV-002] Valid cvId returned': () => res.cvId !== null,
    });

    if (ok) {
      uploadedCvId = res.cvId;
    } else {
      baselineErrorRate.add(1);
    }
  });

  if (!uploadedCvId) {
    sleep(2);
    return;
  }

  // 2. Gửi đơn ứng tuyển đính kèm CV
  const jobList = data.availableJobs || [];
  const targetJobId = jobList.length > 0
    ? jobList[(__ITER + __VU) % jobList.length]
    : '00000000-0000-0000-0000-000000000001';

  group('Submit Application', () => {
    const startTime = Date.now();
    const applyRes = submitApplication(
      BASE_URL,
      token,
      targetJobId,
      uploadedCvId,
      `PERF-CV-002 Baseline application VU ${__VU} iter ${__ITER}`
    );
    applyDuration.add(Date.now() - startTime);

    const ok = check(applyRes.response, {
      '[PERF-CV-002] Apply status 201 or 409 (already applied)': (r) => r.status === 201 || r.status === 409,
      '[PERF-CV-002] Apply p95 < 2000ms': (r) => r.timings.duration < 2000,
    });

    if (ok) {
      baselineErrorRate.add(0);
      if (applyRes.isSuccess) {
        successfulApplications.add(1);
      }
    } else {
      baselineErrorRate.add(1);
    }
  });

  // Think time 2s theo đúng đặc tả yêu cầu
  sleep(2);
}

export function handleSummary(data) {
  return logTestSummary(data, {
    scenarioName: 'PERF-CV-002 — Tải lên CV & Gửi đơn (Baseline 5 VU)',
    slaP95: 2000,
    slaP99: 3000,
    slaError: 0.001,
  });
}

