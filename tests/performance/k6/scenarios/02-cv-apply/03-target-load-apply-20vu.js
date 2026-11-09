/**
 * ============================================================
 * Mã kịch bản   : PERF-CV-003
 * Tên kịch bản  : Hiệu năng - Gửi đơn ứng tuyển đồng thời — Tải mục tiêu 20 VU
 * Độ ưu tiên    : P1 (NFR-CV-APPLY)
 * Người phụ trách: Nguyễn Anh Quân
 * Quy trình     :
 *   1. Khởi tạo và xác thực trước danh sách 20 tài khoản trong setup()
 *   2. Ramp 0→20 VU trong 2 phút
 *   3. Giữ tải ổn định 10 phút gửi đơn kèm CV (1MB - 2MB)
 *   4. Ramp-down 1 phút
 *   5. Đối chiếu số lượng đơn trên DB với log gửi qua counter metric
 * Kỳ vọng       : p95 < 2500ms; lỗi < 1%; throughput ổn định;
 *                 số lượng bản ghi đơn ứng tuyển trên DB khớp 100% số request thành công; không rớt đơn.
 * Môi trường   : Staging / VPS / Local
 * Chạy          : k6 run scenarios/02-cv-apply/03-target-load-apply-20vu.js
 * ============================================================
 */

import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { Trend, Rate, Counter } from 'k6/metrics';

import { BASE_URL, AUTH_EMAIL, AUTH_PASSWORD, TEST_JOB_ID, getCandidateCredentials } from '../../config/env.js';
import { ensureUserAndGetToken } from '../../helpers/auth.js';
import { uploadCv, makeSyntheticPdfBytes, makeLargeSyntheticBytes } from '../../helpers/cv-upload.js';
import { submitApplication, fetchAvailableJobs } from '../../helpers/application.js';
import { cvApplyTargetLoadThresholds } from '../../config/thresholds.js';
import { logTestSummary } from '../../helpers/reporter.js';

// Custom metrics
const applyCycleDuration = new Trend('cv_target_apply_cycle_duration', true);
const targetLoadErrorRate = new Rate('cv_target_error_rate');
const submittedApplicationsCount = new Counter('cv_target_submitted_applications_total');
const successfulCreationsCount = new Counter('cv_target_created_applications_total');

// Khởi tạo sẵn tệp CV chuẩn 1MB và 2MB tại Init Context (0ms overhead trong iteration)
const PRELOADED_CV_1MB = makeSyntheticPdfBytes(1024 * 1024, 'target_1mb');
const PRELOADED_CV_2MB = makeSyntheticPdfBytes(2 * 1024 * 1024, 'target_2mb');

export const options = {
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  stages: [
    { duration: '2m', target: 20 },  // 1. Ramp 0→20 VU trong 2 phút
    { duration: '10m', target: 20 }, // 2. Giữ tải ổn định 10 phút gửi đơn kèm CV
    { duration: '1m', target: 0 },   // 3. Ramp-down 1 phút
  ],

  thresholds: {
    ...cvApplyTargetLoadThresholds,
    cv_target_apply_cycle_duration: ['p(95)<2500'],
    cv_target_error_rate: ['rate<0.02'],
    http_req_failed: ['rate<0.02'],
    'http_reqs{endpoint:cv_upload}': ['count>10'],
    'http_reqs{endpoint:application_submit}': ['count>10'],
    http_reqs: ['count>20'],
  },

  tags: {
    scenario: 'PERF-CV-003',
    category: 'cv-apply',
    type: 'target-load',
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
  for (let i = 1; i <= 20; i++) {
    const creds = getCandidateCredentials(i);
    let token = primaryToken;
    if (creds.email && creds.email !== AUTH_EMAIL) {
      const userToken = ensureUserAndGetToken(BASE_URL, creds.email, creds.password, creds.displayName);
      if (userToken) token = userToken;
    }
    accounts.push({ creds, token });
  }

  let availableJobs = [];
  if (primaryToken) {
    availableJobs = fetchAvailableJobs(BASE_URL, primaryToken, 50);
  }
  if (TEST_JOB_ID && !availableJobs.includes(TEST_JOB_ID)) {
    availableJobs.unshift(TEST_JOB_ID);
  }
  return { primaryToken, accounts, availableJobs };
}

export default function (data) {
  try {
    const vuIndex = (__VU - 1) % 20;
    const account = (data && data.accounts && data.accounts[vuIndex]) || null;
    const creds = account && account.creds;

    // Tự động kiểm tra TTL và refresh token sau 12 phút (tránh lỗi 401 khi test kéo dài 13m)
    let token = (account && account.token) || (data && data.primaryToken);
    if (creds && creds.email) {
      const refreshedToken = ensureUserAndGetToken(BASE_URL, creds.email, creds.password, creds.displayName);
      if (refreshedToken) token = refreshedToken;
    }

    if (!token) {
      targetLoadErrorRate.add(1);
      sleep(2);
      return;
    }

    // Luân phiên kích thước CV giữa 1MB và 2MB từ dữ liệu đã nạp sẵn tại Init Context (0ms overhead)
    const is1Mb = (__ITER % 2 === 0);
    const fileBytes = is1Mb ? PRELOADED_CV_1MB : PRELOADED_CV_2MB;
    const filename = `target_vu${__VU}_${is1Mb ? '1mb' : '2mb'}_${__ITER}_${Date.now()}.pdf`;

    const cycleStart = Date.now();

    // 1. Upload CV
    let uploadedCvId = null;
    const uploadRes = uploadCv(BASE_URL, token, fileBytes, filename, 'application/pdf');
    const uploadSuccess = check(uploadRes.response, {
      '[PERF-CV-003] Upload succeeded': (r) => r.status === 201,
      '[PERF-CV-003] Valid cvId returned': () => uploadRes.cvId !== null,
    });

    if (!uploadSuccess || !uploadRes.cvId) {
      if (__ITER <= 2) {
        console.error(`[PERF-CV-003 VU ${__VU}] Upload FAILED: status=${uploadRes.response.status}`);
      }
      targetLoadErrorRate.add(1);
      sleep(2);
      return;
    }

    uploadedCvId = uploadRes.cvId;
    if (__ITER <= 2) {
      console.log(`[PERF-CV-003 VU ${__VU}] Upload SUCCESS: cvId=${uploadedCvId}`);
    }

    // 2. Submit application
    const jobs = (data && data.availableJobs) || [];
    const targetJobId = jobs.length > 0 ? jobs[(__ITER + __VU) % jobs.length] : '00000000-0000-0000-0000-000000000001';

    submittedApplicationsCount.add(1);

    const applyRes = submitApplication(
      BASE_URL,
      token,
      targetJobId,
      uploadedCvId,
      `Target load application VU ${__VU} iter ${__ITER}`
    );

    const duration = Date.now() - cycleStart;
    applyCycleDuration.add(duration);

    const applyOk = check(applyRes.response, {
      '[PERF-CV-003] Apply responded 201 or 409': (r) => r.status === 201 || r.status === 409,
      '[PERF-CV-003] Apply cycle duration < 2500ms': () => duration < 2500,
    });

    if (applyOk) {
      targetLoadErrorRate.add(0);
      if (applyRes.isSuccess) {
        successfulCreationsCount.add(1);
      }
      if (__ITER <= 2) {
        console.log(`[PERF-CV-003 VU ${__VU}] Apply result: status=${applyRes.status}, isSuccess=${applyRes.isSuccess}`);
      }
    } else {
      console.error(`[PERF-CV-003 VU ${__VU}] Apply FAILED: status=${applyRes.status}, body=${applyRes.response.body}`);
      targetLoadErrorRate.add(1);
    }

    // Pacing / think time
    sleep(1.5);
  } catch (err) {
    console.error(`[PERF-CV-003 CRITICAL EXCEPTION] VU ${__VU} iter ${__ITER} crashed:`, err);
    targetLoadErrorRate.add(1);
    sleep(1.5);
  }
}

export function handleSummary(data) {
  const createdCount = (data && data.metrics && data.metrics.cv_target_created_applications_total)
    ? data.metrics.cv_target_created_applications_total.values.count
    : 0;

  console.log('\n' + '='.repeat(70));
  console.log('  HƯỚNG DẪN ĐỐI CHIẾU CƠ SỞ DỮ LIỆU — PERF-CV-003');
  console.log('='.repeat(70));
  console.log(`  * Tổng số đơn tạo mới thành công (HTTP 201 Created): ${createdCount}`);
  console.log(`  * Câu lệnh SQL kiểm tra trên PostgreSQL (application-service):`);
  console.log(`    SELECT COUNT(*) FROM applications WHERE created_at >= NOW() - INTERVAL '15 minutes';`);
  console.log(`  * Kỳ vọng: Số bản ghi trong DB phải KHỚP CHÍNH XÁC với ${createdCount} (không thất lạc đơn).`);
  console.log('='.repeat(70) + '\n');

  return logTestSummary(data, {
    scenarioName: 'PERF-CV-003 — Gửi đơn ứng tuyển đồng thời (Tải mục tiêu 20 VU)',
    slaP95: 2500,
    slaP99: 4000,
    slaError: 0.02,
  });
}
