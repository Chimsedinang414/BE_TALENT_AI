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
import { ensureUserAndGetToken, getBearerHeaders } from '../../helpers/auth.js';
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
    // Để kiểm thử race condition nộp đơn đồng thời thực thụ (thay vì 100% 409 do nộp lại),
    // mỗi iteration của từng VU sử dụng một tài khoản ứng viên độc lập vừa được tạo hoặc gán riêng:
    const uniqueCandEmail = `dedup_cand_v${__VU}_it${__ITER}_${Date.now()}@talentai.perf`;
    const token = ensureUserAndGetToken(
      BASE_URL,
      uniqueCandEmail,
      'PerfTest@2024!',
      `Dedup Candidate V${__VU} I${__ITER}`
    ) || data.primaryToken;

    if (!token) {
      idempotencyPassRate.add(0);
      sleep(2);
      return;
    }

    // Chuẩn bị 1 CV cho chu kỳ này (sử dụng payload nạp sẵn tại Init Context, 0ms overhead)
    const filename = `dedup_cv_v${__VU}_it${__ITER}_${Date.now()}.pdf`;
    const uploadRes = uploadCv(BASE_URL, token, PRELOADED_CV_50KB, filename, 'application/pdf');

    if (!uploadRes.cvId) {
      idempotencyPassRate.add(0);
      sleep(2);
      return;
    }

    // Chọn 1 job mục tiêu
    const jobs = (data && data.availableJobs) || [];
    const targetJobId = jobs.length > 0 ? jobs[(__ITER + __VU) % jobs.length] : '00000000-0000-0000-0000-000000000001';

    // BẮN 2 REQUEST NỘP ĐƠN ĐỒNG THỜI TUYỆT ĐỐI BẰNG HTTP.BATCH (Tạo áp lực race condition thực sự)
    const applyUrl = `${BASE_URL}/api/v1/applications`;
    const applyBody = JSON.stringify({
      jobId: targetJobId,
      resumeId: uploadRes.cvId,
      coverLetter: `Concurrent Idempotency Race Test VU ${__VU} iter ${__ITER}`,
    });

    const applyParams = {
      headers: getBearerHeaders(token),
      tags: { endpoint: 'application_submit' },
      timeout: '30s',
      responseCallback: http.expectedStatuses(201, 409),
    };

    const responses = http.batch([
      ['POST', applyUrl, applyBody, applyParams],
      ['POST', applyUrl, applyBody, applyParams],
    ]);

    const r1 = responses[0];
    const r2 = responses[1];

    const count201 = responses.filter((r) => r.status === 201).length;
    const count409 = responses.filter((r) => r.status === 409).length;

    if (count201 === 1) {
      firstSubmitSuccessCount.add(1);
    }
    if (count409 >= 1) {
      secondSubmitRejectedCount.add(1);
    }

    // Vi phạm trùng lặp: Nếu cả 2 request cùng trả về 201 Created thì backend bị lỗi concurrency!
    const isDuplicateViolation = count201 > 1;
    if (isDuplicateViolation) {
      duplicateRecordViolations.add(1);
      console.error(`[CRITICAL DEDUP VIOLATION] VU ${__VU} iter ${__ITER}: Cả 2 request đồng thời đều trả về 201 Created!`);
    }

    // Kiểm tra Deadlock DB một cách an toàn (tránh lỗi null body)
    for (const r of responses) {
      if (r.status === 500 && typeof r.body === 'string' && r.body.toLowerCase().includes('deadlock')) {
        deadlockCount.add(1);
      }
    }

    // Tính nhất quán chuẩn: Đúng 1 request tạo thành công (201) và request kia bị từ chối chống nộp trùng (409)
    const isRaceHandledCleanly = (count201 === 1 && count409 === 1);
    check(null, {
      '[PERF-CV-009] Exactly 1 request created (status 201)': () => count201 === 1,
      '[PERF-CV-009] Duplicate rejected with 409 ALREADY_APPLIED': () => count409 >= 1,
      '[PERF-CV-009] Zero duplicate record created (201 count <= 1)': () => count201 <= 1,
    });

    idempotencyPassRate.add(isRaceHandledCleanly ? 1 : 0);

    // Think time
    sleep(2);
  } catch (err) {
    console.error(`[PERF-CV-009 CRITICAL EXCEPTION] VU ${__VU} iter ${__ITER} crashed:`, err);
    idempotencyPassRate.add(0);
    sleep(2);
  }
}

export function handleSummary(data) {
  const dupCount = (data && data.metrics && data.metrics.cv_dedup_duplicate_record_violations)
    ? data.metrics.cv_dedup_duplicate_record_violations.values.count
    : 0;

  console.log('\n' + '='.repeat(70));
  console.log('  HƯỚNG DẪN ĐỐI CHIẾU DỮ LIỆU CHỐNG TRÙNG LẶP — PERF-CV-009');
  console.log('='.repeat(70));
  console.log(`  * Tổng số vi phạm tạo trùng lặp bản ghi (2x 201 Created): ${dupCount}`);
  console.log(`  * Câu lệnh SQL kiểm định toàn vẹn trên PostgreSQL (application-service):`);
  console.log(`    SELECT user_id, job_id, COUNT(*) FROM applications GROUP BY user_id, job_id HAVING COUNT(*) > 1;`);
  console.log(`  * Kỳ vọng: Kết quả trả về 0 DÒNG (Không có bất kỳ cặp user_id & job_id nào bị nhân đôi).`);
  console.log('='.repeat(70) + '\n');

  return logTestSummary(data, {
    scenarioName: 'PERF-CV-009 — Phòng chống tạo bản ghi trùng lặp (Idempotency 10 VU)',
    slaP95: 2000,
    slaP99: 3000,
    slaError: 0.02,
  });
}
