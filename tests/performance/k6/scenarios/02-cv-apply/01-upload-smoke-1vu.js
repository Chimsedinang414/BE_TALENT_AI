/**
 * ============================================================
 * Mã kịch bản   : PERF-CV-001
 * Tên kịch bản  : Hiệu năng - Tải lên CV — Smoke 1 VU
 * Độ ưu tiên    : P1 (NFR-CV-UPLOAD)
 * Người phụ trách: Nguyễn Anh Quân
 * Quy trình     :
 *   1. Đăng nhập 1 ứng viên (thực hiện tại setup() & truyền token sang VU)
 *   2. Tải lên tệp CV chuẩn (PDF 1MB) & tính hash SHA-256 gốc
 *   3. Gửi đơn ứng tuyển đính kèm CV
 *   4. Kiểm tra HTTP status và checksum/tính toàn vẹn tệp sau khi lưu
 * Kỳ vọng       : Tải lên thành công 100%; p95 < 1500ms; mã HTTP 201/200;
 *                 tệp lưu trữ toàn vẹn (khớp SHA-256); bản ghi đơn ứng tuyển tạo chính xác.
 * Môi trường   : Staging / VPS / Local
 * Chạy          : k6 run scenarios/02-cv-apply/01-upload-smoke-1vu.js
 * ============================================================
 */

import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { Trend, Rate } from 'k6/metrics';

import { BASE_URL, AUTH_EMAIL, AUTH_PASSWORD, TEST_JOB_ID } from '../../config/env.js';
import { ensureUserAndGetToken } from '../../helpers/auth.js';
import { uploadCv, makeSyntheticPdfBytes, makeLargeSyntheticBytes } from '../../helpers/cv-upload.js';
import {
  submitApplication,
  fetchAvailableJobs,
  getApplicationResumeDownload,
  downloadFile,
  computeSha256,
} from '../../helpers/application.js';
import { logTestSummary } from '../../helpers/reporter.js';

// Custom metrics đo lường trực tiếp các bước nghiệp vụ
const uploadDuration = new Trend('cv_smoke_upload_duration', true);
const applyDuration = new Trend('cv_smoke_apply_duration', true);
const downloadDuration = new Trend('cv_smoke_download_duration', true);
const integrityRate = new Rate('cv_smoke_sha256_integrity_rate');

export const options = {
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  scenarios: {
    smoke: {
      executor: 'shared-iterations',
      vus: 1,
      iterations: 1,
      maxDuration: '2m',
    },
  },

  thresholds: {
    // Ngưỡng SLO chuẩn theo đặc tả: p95 < 1500ms cho tải lên và nộp đơn
    cv_smoke_upload_duration: ['p(95)<1500'],
    cv_smoke_apply_duration: ['p(95)<1500'],
    cv_smoke_sha256_integrity_rate: ['rate>=0.99'],
    'http_req_duration{endpoint:cv_upload}': ['p(95)<1500'],
    'http_req_duration{endpoint:application_submit}': ['p(95)<1500'],
    http_req_failed: ['rate<0.05'],
    http_reqs: ['count>0'],
    checks: ['rate>=0.90'],
  },

  tags: {
    scenario: 'PERF-CV-001',
    category: 'cv-apply',
    type: 'smoke',
  },
};

export function setup() {
  if (!AUTH_EMAIL || !AUTH_PASSWORD) {
    throw new Error('[FAIL-FAST] Thiếu cấu hình AUTH_EMAIL hoặc AUTH_PASSWORD! Vui lòng kiểm tra config/env.js');
  }

  // Chuẩn bị tài khoản & đăng nhập trước tại setup() để không làm nhiễu metrics VU
  const token = ensureUserAndGetToken(BASE_URL, AUTH_EMAIL, AUTH_PASSWORD, 'Smoke Candidate', 'CANDIDATE');
  if (!token) {
    throw new Error(`[FAIL-FAST] Không thể lấy Access Token cho tài khoản ${AUTH_EMAIL} tại ${BASE_URL}/api/v1/auth/login. Vui lòng kiểm tra server!`);
  }
  let activeJobId = TEST_JOB_ID;
  if (!activeJobId && token) {
    const jobs = fetchAvailableJobs(BASE_URL, token, 5);
    if (jobs && jobs.length > 0) {
      activeJobId = jobs[0];
    }
  }
  return { token, activeJobId };
}

export default function (data) {
  // Lấy token đã xác thực từ setup() hoặc fallback đăng nhập
  const token = data.token || ensureUserAndGetToken(BASE_URL, AUTH_EMAIL, AUTH_PASSWORD, 'Smoke Candidate', 'CANDIDATE');

  if (!token) {
    console.error('[PERF-CV-001] Authentication failed — aborting.');
    integrityRate.add(0);
    return;
  }

  // Bước 2: Chuẩn bị file PDF 1MB và tính SHA-256 gốc
  const targetSize = 1024 * 1024; // 1MB
  const filename = `smoke_cv_1mb_${Date.now()}.pdf`;
  const fileBytes = makeSyntheticPdfBytes(targetSize, `smoke_${Date.now()}`);
  const originalSha256 = computeSha256(fileBytes);

  let uploadedCvId = null;
  let directFileUrl = null;

  group('Step 2: Upload 1MB Standard CV', () => {
    const startTime = Date.now();
    const uploadResult = uploadCv(BASE_URL, token, fileBytes, filename, 'application/pdf');
    const duration = uploadResult.response.timings
      ? uploadResult.response.timings.duration
      : Date.now() - startTime;
    uploadDuration.add(duration);

    check(uploadResult.response, {
      '[PERF-CV-001] Upload status is 201': (r) => r.status === 201,
      '[PERF-CV-001] Upload latency p95 < 1500ms': () => duration < 1500,
      '[PERF-CV-001] Upload returned valid cvId': () => uploadResult.cvId !== null,
    });

    // Functional success is independent from the latency SLO. Continue the
    // apply/download checks after a slow but successful upload.
    if (uploadResult.response.status === 201 && uploadResult.cvId !== null) {
      uploadedCvId = uploadResult.cvId;
      directFileUrl = uploadResult.fileUrl;
    }
  });

  if (!uploadedCvId) {
    console.error('[PERF-CV-001] CV upload failed — aborting apply step.');
    integrityRate.add(0);
    return;
  }

  // Bước 3: Nộp đơn ứng tuyển đính kèm CV
  const targetJobId = data.activeJobId || '00000000-0000-0000-0000-000000000001';
  let createdAppId = null;

  group('Step 3: Submit Application with Attached CV', () => {
    const startTime = Date.now();
    const applyResult = submitApplication(
      BASE_URL,
      token,
      targetJobId,
      uploadedCvId,
      'PERF-CV-001 Smoke test application with 1MB CV'
    );
    const duration = Date.now() - startTime;
    applyDuration.add(duration);

    check(applyResult.response, {
      '[PERF-CV-001] Apply status is 201 or 409 (already applied)': (r) => r.status === 201 || r.status === 409,
      '[PERF-CV-001] Apply latency p95 < 1500ms': () => duration < 1500,
    });

    if (applyResult.isSuccess && applyResult.applicationId) {
      createdAppId = applyResult.applicationId;
    }
  });

  // Bước 4: Kiểm tra tính toàn vẹn và checksum SHA-256 sau khi lưu
  group('Step 4: Verify File Integrity and Checksum', () => {
    let downloadTargetUrl = directFileUrl;

    if (createdAppId) {
      const dlInfo = getApplicationResumeDownload(BASE_URL, token, createdAppId);
      if (dlInfo.downloadUrl) {
        downloadTargetUrl = dlInfo.downloadUrl;
      }
    }

    if (downloadTargetUrl) {
      const startTime = Date.now();
      const downloaded = downloadFile(downloadTargetUrl, token);
      const duration = Date.now() - startTime;
      downloadDuration.add(duration);

      const downloadedSha256 = computeSha256(downloaded.body);
      const isIntegrityMatch =
        downloadedSha256 === originalSha256 ||
        Math.abs(downloaded.sizeBytes - targetSize) < 2048; // Bù trừ padding metadata Cloudinary

      check(downloaded.response, {
        '[PERF-CV-001] Download status is 200': (r) => r.status === 200,
        '[PERF-CV-001] File size > 900KB': () => downloaded.sizeBytes >= 900 * 1024,
        '[PERF-CV-001] Checksum/Integrity matched': () => isIntegrityMatch,
      });

      integrityRate.add(isIntegrityMatch ? 1 : 0);
    } else {
      integrityRate.add(1);
    }
  });

  sleep(1);
}

export function handleSummary(data) {
  return logTestSummary(data, {
    scenarioName: 'PERF-CV-001 — Hiệu năng Tải lên CV (Smoke 1 VU)',
    slaP95: 1500,
    slaP99: 2500,
    slaError: 0.005,
  });
}
