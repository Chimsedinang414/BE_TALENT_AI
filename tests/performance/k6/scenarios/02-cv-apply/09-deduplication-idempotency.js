/**
 * ============================================================
 * Mã kịch bản   : PERF-CV-009
 * Tên kịch bản  : Hiệu năng - Phòng chống tạo bản ghi trùng lặp khi nộp đơn lặp lại
 * Độ ưu tiên    : P1 (NFR-CV-INTEGRITY)
 * Người phụ trách: Nguyễn Anh Quân
 * Quy trình     :
 *   1. Khởi tạo 10 tài khoản ứng viên trong setup()
 *   2. 10 VU gửi liên tiếp 2 request nộp đơn cùng 1 ứng viên vào 1 job
 *      trong khoảng cách cực ngắn 100ms (idempotency / double submit test)
 *   3. Chạy trong 5 phút
 *   4. Đối chiếu số bản ghi và mã phản hồi (request 1 -> 201, request 2 -> 409 ALREADY_APPLIED)
 * Kỳ vọng       : Không có bản ghi đơn ứng tuyển bị nhân đôi (duplicate records);
 *                 request thứ 2 được xử lý idempotent hoặc từ chối hợp lệ (409);
 *                 tính nhất quán dữ liệu 100%; DB không bị deadlock khi tranh chấp.
 * Môi trường   : Staging / VPS / Local
 * Chạy          : k6 run scenarios/02-cv-apply/09-deduplication-idempotency.js
 * ============================================================
 */

import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { Rate, Counter } from 'k6/metrics';

import { BASE_URL, AUTH_EMAIL, AUTH_PASSWORD, TEST_JOB_ID, getCandidateCredentials } from '../../config/env.js';
import { ensureUserAndGetToken } from '../../helpers/auth.js';
import { uploadCv, makeSyntheticPdfBytes } from '../../helpers/cv-upload.js';
import { submitApplication, fetchAvailableJobs } from '../../helpers/application.js';
import { cvApplyDeduplicationThresholds } from '../../config/thresholds.js';
import { logTestSummary } from '../../helpers/reporter.js';

// Custom metrics
const duplicateRecordViolations = new Counter('cv_dedup_duplicate_record_violations');
const deadlockCount = new Counter('cv_dedup_deadlock_count');
const idempotencyPassRate = new Rate('cv_dedup_idempotency_pass_rate');
const firstSubmitSuccessCount = new Counter('cv_dedup_first_submit_201_count');
const secondSubmitRejectedCount = new Counter('cv_dedup_second_submit_409_count');

// Khởi tạo trước tệp CV 50KB tại Init Context (0ms overhead trong iteration)
const PRELOADED_CV_50KB = makeSyntheticPdfBytes(50 * 1024, 'dedup_50kb');

export const options = {
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  vus: 10,
  duration: '5m',

  thresholds: {
    ...cvApplyDeduplicationThresholds,
    // Tuyệt đối không được phép sinh trùng lặp bản ghi trong DB
    cv_dedup_duplicate_record_violations: ['count==0'],
    // Không được xảy ra deadlock trong DB
    cv_dedup_deadlock_count: ['count==0'],
    cv_dedup_idempotency_pass_rate: ['rate>=0.95'],
    checks: ['rate>=0.95'],
    'http_reqs{endpoint:cv_upload}': ['count>10'],
    'http_reqs{endpoint:application_submit}': ['count>10'],
    http_reqs: ['count>20'],
  },

  tags: {
    scenario: 'PERF-CV-009',
    category: 'cv-integrity',
    type: 'deduplication',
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

  const accounts = [];
  for (let i = 1; i <= 10; i++) {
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
    availableJobs = fetchAvailableJobs(BASE_URL, primaryToken, 30);
  }
  return { primaryToken, accounts, availableJobs };
}

export default function (data) {
  try {
    const vuIndex = (__VU - 1) % 10;
    const account = (data && data.accounts && data.accounts[vuIndex]) || null;
    const token = (account && account.token) || (data && data.primaryToken);

    if (!token) {
      idempotencyPassRate.add(0);
      sleep(2);
      return;
    }

    // Chuẩn bị 1 CV cho chu kỳ này (sử dụng payload nạp sẵn tại Init Context, 0ms overhead)
    const filename = `dedup_cv_vu${__VU}_iter${__ITER}_${Date.now()}.pdf`;
    const uploadRes = uploadCv(BASE_URL, token, PRELOADED_CV_50KB, filename, 'application/pdf');

    if (!uploadRes.cvId) {
      idempotencyPassRate.add(0);
      sleep(2);
      return;
    }

    // Chọn 1 job cố định cho chu kỳ này của VU
    const jobs = (data && data.availableJobs) || [];
    const targetJobId = jobs.length > 0 ? jobs[(__ITER * 10 + __VU) % jobs.length] : '00000000-0000-0000-0000-000000000001';

    let req1Status = 0;
    let req2Status = 0;

    group('Double Submit: Request 1', () => {
      const res1 = submitApplication(
        BASE_URL,
        token,
        targetJobId,
        uploadRes.cvId,
        `Idempotency test request 1 VU ${__VU} iter ${__ITER}`
      );
      req1Status = res1.status;

      if (res1.status === 201) {
        firstSubmitSuccessCount.add(1);
      }
    });

    // Khoảng cách ngắn 100ms (0.1 giây) giữa 2 request
    sleep(0.1);

    group('Double Submit: Request 2 (Duplicate Attempt in 100ms)', () => {
      const res2 = submitApplication(
        BASE_URL,
        token,
        targetJobId,
        uploadRes.cvId,
        `Idempotency test request 2 (duplicate) VU ${__VU} iter ${__ITER}`
      );
      req2Status = res2.status;

      if (res2.isAlreadyApplied || res2.status === 409) {
        secondSubmitRejectedCount.add(1);
      } else if (res2.status === 201) {
        // Cả 2 request cùng thành công 201 là vi phạm trùng lặp bản ghi!
        duplicateRecordViolations.add(1);
      }

      if (res2.status === 500 && res2.response.body && res2.response.body.toLowerCase().includes('deadlock')) {
        deadlockCount.add(1);
      }
    });

    // Kiểm tra tính nhất quán: Request 2 PHẢI bị từ chối 409 (hoặc xử lý idempotent hợp lệ)
    const isConsistent =
      (req1Status === 201 && (req2Status === 409 || req2Status === 200)) ||
      (req1Status === 409 && req2Status === 409);

    check(null, {
      '[PERF-CV-009] No duplicate record created': () => req2Status !== 201 || req1Status !== 201,
      '[PERF-CV-009] Request 2 rejected with 409 ALREADY_APPLIED or idempotent': () =>
        req2Status === 409 || req2Status === 200,
      '[PERF-CV-009] Consistency preserved': () => isConsistent,
    });

    idempotencyPassRate.add(isConsistent ? 1 : 0);

    // Think time
    sleep(2);
  } catch (err) {
    console.error(`[PERF-CV-009 CRITICAL EXCEPTION] VU ${__VU} iter ${__ITER} crashed:`, err);
    idempotencyPassRate.add(0);
    sleep(2);
  }
}

export function handleSummary(data) {
  return logTestSummary(data, {
    scenarioName: 'PERF-CV-009 — Phòng chống tạo bản ghi trùng lặp (Idempotency 10 VU)',
    slaP95: 2000,
    slaP99: 3000,
    slaError: 0.02,
  });
}
