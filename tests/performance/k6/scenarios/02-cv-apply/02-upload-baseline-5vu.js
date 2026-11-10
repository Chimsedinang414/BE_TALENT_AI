/**
 * ============================================================
 * Mã kịch bản   : PERF-CV-002
 * Tên kịch bản  : Hiệu năng - Tải lên CV & Gửi đơn — Baseline 5 VU
 * Độ ưu tiên    : P1 (NFR-CV-UPLOAD)
 * Người phụ trách: Nguyễn Anh Quân
 * Quy trình     :
 *   1. Khởi tạo 5 tài khoản ứng viên độc lập trong setup()
 *   2. Ramp-up 5 VU trong 30s
 *   3. Mỗi VU dùng token riêng tải lên CV 1MB và nộp đơn đồng thời
 *   4. Duy trì 5 phút với think time 2s
 *   5. Đo RPS, response time, lỗi
 * Kỳ vọng       : Tỷ lệ lỗi http_req_failed = 0.00%; p95 < 2000ms; không timeout;
 *                 100% đơn ứng tuyển và tệp đính kèm được lưu đủ, không trùng lặp.
 * Môi trường   : Staging / VPS / Local
 * Chạy          : k6 run scenarios/02-cv-apply/02-upload-baseline-5vu.js
 * ============================================================
 */

import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { Trend, Rate, Counter } from 'k6/metrics';

import { BASE_URL, AUTH_EMAIL, AUTH_PASSWORD, TEST_JOB_ID, getCandidateCredentials } from '../../config/env.js';
import { ensureUserAndGetToken } from '../../helpers/auth.js';
import { uploadCv, makeSyntheticPdfBytes, makeLargeSyntheticBytes } from '../../helpers/cv-upload.js';
import { submitApplication, fetchAvailableJobs } from '../../helpers/application.js';
import { cvApplyBaselineThresholds } from '../../config/thresholds.js';
import { logTestSummary } from '../../helpers/reporter.js';

// Custom metrics
const uploadDuration = new Trend('cv_baseline_upload_duration', true);
const applyDuration = new Trend('cv_baseline_apply_duration', true);
const baselineErrorRate = new Rate('cv_baseline_error_rate');
const successfulApplications = new Counter('cv_baseline_successful_apps');
const alreadyAppliedResponses = new Counter('cv_baseline_already_applied_total');

// Khởi tạo sẵn tệp CV chuẩn 1MB một lần duy nhất tại Init Context (0ms CPU trong iteration)
const PRELOADED_CV_1MB = makeSyntheticPdfBytes(1024 * 1024, 'baseline_1mb');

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
    cv_baseline_error_rate: ['rate<0.01'],
    cv_baseline_successful_apps: ['count>10'],
    'http_reqs{endpoint:cv_upload}': ['count>10'],
    'http_reqs{endpoint:application_submit}': ['count>10'],
    http_reqs: ['count>20'],
  },

  tags: {
    scenario: 'PERF-CV-002',
    category: 'cv-apply',
    type: 'baseline',
  },
};

export function setup() {
  if (!AUTH_EMAIL || !AUTH_PASSWORD) {
    throw new Error('[FAIL-FAST] Thiếu cấu hình AUTH_EMAIL hoặc AUTH_PASSWORD! Vui lòng truyền qua --env hoặc kiểm tra file config/env.js');
  }

  const primaryToken = ensureUserAndGetToken(BASE_URL, AUTH_EMAIL, AUTH_PASSWORD, 'Perf Candidate Primary');
  if (!primaryToken) {
    throw new Error(`[FAIL-FAST] Không thể lấy Access Token cho tài khoản ${AUTH_EMAIL} tại ${BASE_URL}/api/v1/auth/login. Vui lòng kiểm tra server!`);
  }

  const accounts = [];
  for (let i = 1; i <= 5; i++) {
    const creds = getCandidateCredentials(i);
    let token = primaryToken;
    if (creds.email && creds.email !== AUTH_EMAIL) {
      const userToken = ensureUserAndGetToken(BASE_URL, creds.email, creds.password, creds.displayName);
      if (userToken) token = userToken;
    }
    accounts.push({ creds, token });
  }

  let availableJobs = [];
  if (TEST_JOB_ID) {
    availableJobs = [TEST_JOB_ID];
  } else if (primaryToken) {
    availableJobs = fetchAvailableJobs(BASE_URL, primaryToken, 10);
  }

  console.log(`[PERF-CV-002 setup] Ready: primaryToken acquired, availableJobs count=${availableJobs.length}`);
  return { primaryToken, accounts, availableJobs };
}

export default function (data) {
  try {
    const vuIndex = (__VU - 1) % 5;
    const account = (data && data.accounts && data.accounts[vuIndex]) || null;
    const token = (account && account.token) || (data && data.primaryToken);

    if (!token) {
      console.error(`[PERF-CV-002 VU ${__VU}] Token is null/undefined! data=`, JSON.stringify(data));
      baselineErrorRate.add(1);
      sleep(2);
      return;
    }

    if (__ITER === 0) {
      console.log(`[PERF-CV-002 VU ${__VU}] Started execution with valid token.`);
    }

    // 1. Tải lên tệp CV chuẩn 1MB (tái sử dụng payload 1MB đã nạp sẵn ở Init context)
    const filename = `baseline_vu${__VU}_iter${__ITER}_${Date.now()}.pdf`;

    let uploadedCvId = null;
    group('Upload 1MB CV', () => {
      const startTime = Date.now();
      const res = uploadCv(BASE_URL, token, PRELOADED_CV_1MB, filename, 'application/pdf');
      const duration = Date.now() - startTime;
      uploadDuration.add(duration);

      const ok = check(res.response, {
        '[PERF-CV-002] Upload status is 201': (r) => r.status === 201,
        '[PERF-CV-002] Upload p95 < 2000ms': () => duration < 2000,
        '[PERF-CV-002] Valid cvId returned': () => res.cvId !== null,
      });

      if (ok) {
        uploadedCvId = res.cvId;
        if (__ITER <= 2) {
          console.log(`[PERF-CV-002 VU ${__VU}] Upload SUCCESS: cvId=${res.cvId}, duration=${duration}ms`);
        }
      } else {
        console.error(`[PERF-CV-002 VU ${__VU}] Upload FAILED: status=${res.response.status}, body=${res.response.body}`);
        baselineErrorRate.add(1);
      }
    });

    if (!uploadedCvId) {
      sleep(2);
      return;
    }

    // 2. Gửi đơn ứng tuyển đính kèm CV
    const jobList = (data && data.availableJobs) || [];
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
      const duration = Date.now() - startTime;
      applyDuration.add(duration);

      const ok = check(applyRes.response, {
        '[PERF-CV-002] Apply status 201 or 409 (already applied)': (r) => r.status === 201 || r.status === 409,
        '[PERF-CV-002] Apply p95 < 2000ms': () => duration < 2000,
      });

      if (ok) {
        baselineErrorRate.add(0);
        if (applyRes.isSuccess) {
          successfulApplications.add(1);
        } else if (applyRes.isAlreadyApplied) {
          // 409 is an expected business conflict, but it is not a new application.
          alreadyAppliedResponses.add(1);
        }
        if (__ITER <= 2) {
          console.log(`[PERF-CV-002 VU ${__VU}] Apply result: status=${applyRes.status}, isSuccess=${applyRes.isSuccess}`);
        }
      } else {
        console.error(`[PERF-CV-002 VU ${__VU}] Apply FAILED: status=${applyRes.status}, body=${applyRes.response.body}`);
        baselineErrorRate.add(1);
      }
    });

    // Think time 2s theo đặc tả
    sleep(2);
  } catch (err) {
    console.error(`[PERF-CV-002 CRITICAL EXCEPTION] VU ${__VU} iter ${__ITER} crashed:`, err);
    baselineErrorRate.add(1);
    sleep(2);
  }
}

export function handleSummary(data) {
  return logTestSummary(data, {
    scenarioName: 'PERF-CV-002 — Tải lên CV & Gửi đơn (Baseline 5 VU)',
    slaP95: 2000,
    slaP99: 3000,
    slaError: 0.01,
  });
}
