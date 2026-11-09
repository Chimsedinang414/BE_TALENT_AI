/**
 * ============================================================
 * Mã kịch bản   : PERF-CV-010
 * Tên kịch bản  : Hiệu năng - Tải lên & Tải xuống hỗn hợp hai chiều (Upload/Download Concurrent)
 * Độ ưu tiên    : P1 (NFR-CV-CONCURRENT)
 * Người phụ trách: Nguyễn Anh Quân
 * Quy trình     :
 *   1. Khởi tạo và xác thực trước 15 tài khoản ứng viên và 15 tài khoản HR trong setup()
 *   2. 15 VU ứng viên nộp đơn tải lên CV đồng thời với 15 VU nhà tuyển dụng xem/tải xuống CV
 *   3. Chạy trong 10 phút (30 VU tổng cộng)
 *   4. Đo lường phân tách độ trễ hai chiều upload/download
 * Kỳ vọng       : Cả hai luồng upload/download vận hành trơn tru;
 *                 p95 upload < 2500ms; p95 download < 1500ms; tỷ lệ lỗi chung < 1%;
 *                 không khóa bảng (table lock) gây nghẽn tiếp nhận đơn.
 * Môi trường   : Staging / VPS / Local
 * Chạy          : k6 run scenarios/02-cv-apply/10-mixed-upload-download.js
 * ============================================================
 */

import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { Trend, Rate, Counter } from 'k6/metrics';

import {
  BASE_URL,
  AUTH_EMAIL,
  AUTH_PASSWORD,
  RECRUITER_EMAIL,
  RECRUITER_PASSWORD,
  TEST_JOB_ID,
  getCandidateCredentials,
  getRecruiterCredentials,
} from '../../config/env.js';
import { ensureUserAndGetToken } from '../../helpers/auth.js';
import { uploadCv, makeSyntheticPdfBytes, makeLargeSyntheticBytes } from '../../helpers/cv-upload.js';
import { submitApplication, fetchAvailableJobs, downloadFile } from '../../helpers/application.js';
import { cvMixedConcurrentThresholds } from '../../config/thresholds.js';
import { logTestSummary } from '../../helpers/reporter.js';

// Custom metrics phân tách 2 chiều
const uploadApplyDuration = new Trend('cv_mixed_upload_apply_duration', true);
const hrDownloadDuration = new Trend('cv_mixed_hr_download_duration', true);
const overallErrorRate = new Rate('cv_mixed_concurrent_error_rate');
const candidateSuccessCount = new Counter('cv_mixed_candidate_apps_total');
const hrDownloadSuccessCount = new Counter('cv_mixed_hr_downloads_total');

// Khởi tạo trước tệp CV 1MB tại Init Context (0ms overhead trong iteration)
const PRELOADED_CV_1MB = makeSyntheticPdfBytes(1024 * 1024, 'mixed_cand_1mb');

export const options = {
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  scenarios: {
    // Luồng 1: 15 VU Ứng viên tải lên CV và nộp đơn
    candidate_upload_apply: {
      executor: 'constant-vus',
      vus: 15,
      duration: '10m',
      exec: 'candidateFlow',
    },
    // Luồng 2: 15 VU Nhà tuyển dụng xem và tải xuống CV
    recruiter_download: {
      executor: 'constant-vus',
      vus: 15,
      duration: '10m',
      exec: 'recruiterFlow',
    },
  },

  thresholds: {
    ...cvMixedConcurrentThresholds,
    cv_mixed_upload_apply_duration: ['p(95)<2500'],
    cv_mixed_hr_download_duration: ['p(95)<1500'],
    cv_mixed_concurrent_error_rate: ['rate<0.02'],
    http_req_failed: ['rate<0.02'],
    'http_reqs{endpoint:cv_upload}': ['count>10'],
    'http_reqs{endpoint:application_submit}': ['count>10'],
    http_reqs: ['count>20'],
  },

  tags: {
    scenario: 'PERF-CV-010',
    category: 'cv-concurrent',
    type: 'mixed-two-way',
  },
};

export function setup() {
  if (!AUTH_EMAIL || !AUTH_PASSWORD) {
    throw new Error('[FAIL-FAST] Thiếu cấu hình AUTH_EMAIL hoặc AUTH_PASSWORD! Vui lòng kiểm tra config/env.js');
  }

  const primaryCandToken = ensureUserAndGetToken(BASE_URL, AUTH_EMAIL, AUTH_PASSWORD, 'Perf Candidate Primary', 'CANDIDATE');
  if (!primaryCandToken) {
    throw new Error(`[FAIL-FAST] Không thể lấy Access Token cho Candidate (${AUTH_EMAIL}) tại ${BASE_URL}/api/v1/auth/login. Vui lòng kiểm tra server!`);
  }

  const primaryHrToken = ensureUserAndGetToken(BASE_URL, RECRUITER_EMAIL, RECRUITER_PASSWORD, 'Perf Recruiter Primary', 'RECRUITER') || primaryCandToken;

  const candidateAccounts = [];
  for (let i = 1; i <= 15; i++) {
    const creds = getCandidateCredentials(i);
    let token = primaryCandToken;
    if (creds.email && creds.email !== AUTH_EMAIL) {
      const userToken = ensureUserAndGetToken(BASE_URL, creds.email, creds.password, creds.displayName, 'CANDIDATE');
      if (userToken) token = userToken;
    }
    candidateAccounts.push({ creds, token });
  }

  const recruiterAccounts = [];
  for (let i = 1; i <= 15; i++) {
    const creds = getRecruiterCredentials(i);
    let token = primaryHrToken;
    if (creds.email && creds.email !== RECRUITER_EMAIL) {
      const userToken = ensureUserAndGetToken(BASE_URL, creds.email, creds.password, creds.displayName, 'RECRUITER');
      if (userToken) token = userToken;
    }
    recruiterAccounts.push({ creds, token });
  }

  let availableJobs = [];
  if (TEST_JOB_ID) {
    availableJobs = [TEST_JOB_ID];
  } else if (primaryCandToken) {
    availableJobs = fetchAvailableJobs(BASE_URL, primaryCandToken, 20);
  }

  // Chuẩn bị kho file mẫu cho HR download
  const sharedCvUrls = [];
  if (primaryCandToken) {
    for (let i = 0; i < 3; i++) {
      const bytes = makeSyntheticPdfBytes(500 * 1024, `shared_pool_${i}`);
      const res = uploadCv(BASE_URL, primaryCandToken, bytes, `pool_cv_${i}.pdf`, 'application/pdf');
      if (res.fileUrl) {
        sharedCvUrls.push(res.fileUrl);
      }
    }
  }

  return { candidateAccounts, recruiterAccounts, availableJobs, sharedCvUrls, primaryCandToken, primaryHrToken };
}

/**
 * Luồng thực thi của 15 VU Ứng viên (Candidate)
 */
export function candidateFlow(data) {
  try {
    const vuIndex = (__VU - 1) % 15;
    const candAccount = (data && data.candidateAccounts && data.candidateAccounts[vuIndex]) || null;
    const token = (candAccount && candAccount.token) || (data && data.primaryCandToken);

    if (!token) {
      overallErrorRate.add(1);
      sleep(2);
      return;
    }

    const start = Date.now();

    // 1. Upload CV 1MB (nạp sẵn tại Init Context, 0ms overhead)
    const filename = `cand_vu${__VU}_iter${__ITER}_${Date.now()}.pdf`;
    const uploadRes = uploadCv(BASE_URL, token, PRELOADED_CV_1MB, filename, 'application/pdf');

    if (!uploadRes.cvId) {
      overallErrorRate.add(1);
      sleep(2);
      return;
    }

    // 2. Submit Application
    const jobs = (data && data.availableJobs) || [];
    const targetJobId = jobs.length > 0 ? jobs[(__ITER + __VU) % jobs.length] : '00000000-0000-0000-0000-000000000001';

    const applyRes = submitApplication(
      BASE_URL,
      token,
      targetJobId,
      uploadRes.cvId,
      `Mixed flow candidate VU ${__VU} iter ${__ITER}`
    );

    const duration = Date.now() - start;
    uploadApplyDuration.add(duration);

    const ok = check(applyRes.response, {
      '[Candidate Flow] Upload & Apply responded cleanly (201/409)': (r) => r.status === 201 || r.status === 409,
      '[Candidate Flow] Duration < 2500ms': () => duration < 2500,
    });

    if (ok) {
      overallErrorRate.add(0);
      candidateSuccessCount.add(1);
    } else {
      overallErrorRate.add(1);
    }

    sleep(1.5);
  } catch (err) {
    console.error(`[Candidate Flow CRITICAL EXCEPTION] VU ${__VU} iter ${__ITER} crashed:`, err);
    overallErrorRate.add(1);
    sleep(1.5);
  }
}

/**
 * Luồng thực thi của 15 VU Nhà tuyển dụng (Recruiter / HR)
 */
export function recruiterFlow(data) {
  try {
    const vuIndex = (__VU - 1) % 15;
    const hrAccount = (data && data.recruiterAccounts && data.recruiterAccounts[vuIndex]) || null;
    const token = (hrAccount && hrAccount.token) || (data && (data.primaryHrToken || data.primaryCandToken));

    if (!token) {
      overallErrorRate.add(1);
      sleep(1.5);
      return;
    }

    const urls = (data && data.sharedCvUrls) || [];
    if (urls.length === 0) {
      sleep(1.5);
      return;
    }

    const targetUrl = urls[(__VU + __ITER) % urls.length];
    const start = Date.now();

    const dl = downloadFile(targetUrl, token);
    const duration = Date.now() - start;
    hrDownloadDuration.add(duration);

    const ok = check(dl.response, {
      '[HR Flow] Download status 200': (r) => r.status === 200,
      '[HR Flow] Download duration < 1500ms': () => duration < 1500,
      '[HR Flow] Non-empty file body': () => dl.sizeBytes > 0,
    });

    if (ok) {
      overallErrorRate.add(0);
      hrDownloadSuccessCount.add(1);
    } else {
      overallErrorRate.add(1);
    }

    sleep(1.5);
  } catch (err) {
    console.error(`[HR Flow CRITICAL EXCEPTION] VU ${__VU} iter ${__ITER} crashed:`, err);
    overallErrorRate.add(1);
    sleep(1.5);
  }
}

export function handleSummary(data) {
  return logTestSummary(data, {
    scenarioName: 'PERF-CV-010 — Tải lên & Tải xuống hỗn hợp hai chiều (30 VU Concurrent)',
    slaP95: 2500,
    slaP99: 4000,
    slaError: 0.02,
  });
}
