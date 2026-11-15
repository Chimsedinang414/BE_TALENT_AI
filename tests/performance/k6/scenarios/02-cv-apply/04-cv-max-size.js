/**
 * ============================================================
 * Mã kịch bản   : PERF-CV-004
 * Tên kịch bản  : Hiệu năng - Tải lên CV sát giới hạn dung lượng (Max Size)
 * Độ ưu tiên    : P2 (NFR-CV-UPLOAD)
 * Người phụ trách: Nguyễn Anh Quân
 * Quy trình     :
 *   1. Sử dụng tệp CV định dạng PDF sát ngưỡng tối đa (~4.8MB / 5MB cấu hình)
 *   2. 5 VU thực hiện tải lên và nộp đơn liên tục trong 5 phút
 *   3. Giám sát I/O, RAM, bandwidth, kích thước tệp lưu trữ không bị truncate
 * Kỳ vọng       : Tải lên thành công các tệp hợp lệ; p95 < 4000ms; không lỗi Out-of-Memory;
 *                 tệp lưu nguyên vẹn không bị cắt ngắn (truncate); DB ghi nhận đủ.
 * Môi trường   : Staging / VPS / Local
 * Chạy          : k6 run scenarios/02-cv-apply/04-cv-max-size.js
 * ============================================================
 */

import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { Trend, Rate, Counter } from 'k6/metrics';

import { BASE_URL, AUTH_EMAIL, AUTH_PASSWORD, TEST_JOB_ID, getCandidateCredentials } from '../../config/env.js';
import { ensureUserAndGetToken } from '../../helpers/auth.js';
import { uploadCv, makeSyntheticPdfBytes, makeLargeSyntheticBytes } from '../../helpers/cv-upload.js';
import { submitApplication, fetchAvailableJobs, downloadFile } from '../../helpers/application.js';
import { cvApplyMaxSizeThresholds } from '../../config/thresholds.js';
import { logTestSummary } from '../../helpers/reporter.js';

// Custom metrics
const maxSizeUploadDuration = new Trend('cv_max_size_upload_duration', true);
const maxSizeApplyDuration = new Trend('cv_max_size_apply_duration', true);
const truncateFailureCount = new Counter('cv_max_size_truncate_failures');
const maxSizeErrorRate = new Rate('cv_max_size_error_rate');

// Khởi tạo trước tệp CV 4.8MB tại Init Context (0ms overhead trong iteration)
const PRELOADED_CV_4800KB = makeSyntheticPdfBytes(Math.floor(4.8 * 1024 * 1024), 'max_size_4800kb');
const PRELOADED_CV_4800KB_SHA = computeSha256(PRELOADED_CV_4800KB);

export const options = {
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  stages: [
    { duration: '30s', target: 5 }, // Ramp-up
    { duration: '5m', target: 5 },  // 5 VU chạy liên tục trong 5 phút
    { duration: '30s', target: 0 }, // Ramp-down
  ],

  thresholds: {
    ...cvApplyMaxSizeThresholds,
    cv_max_size_upload_duration: ['p(95)<4000'],
    cv_max_size_apply_duration: ['p(95)<3000'],
    cv_max_size_error_rate: ['rate<0.01'],
    http_req_failed: ['rate<0.01'],
    'http_reqs{endpoint:cv_upload}': ['count>5'],
    'http_reqs{endpoint:application_submit}': ['count>5'],
    http_reqs: ['count>10'],
  },

  tags: {
    scenario: 'PERF-CV-004',
    category: 'cv-apply',
    type: 'max-size',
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

  let availableJobs = [];
  if (TEST_JOB_ID) {
    availableJobs = [TEST_JOB_ID];
  } else if (primaryToken) {
    availableJobs = fetchAvailableJobs(BASE_URL, primaryToken, 10);
  }
  return { primaryToken, availableJobs };
}

export default function (data) {
  try {
    const token = data && data.primaryToken;

    if (!token) {
      maxSizeErrorRate.add(1);
      sleep(2);
      return;
    }

    // 4.8 MB (~4,915,200 bytes) - Sát ngưỡng trần 5 MB (nạp sẵn từ Init Context, 0ms overhead)
    const filename = `max_size_4800kb_vu${__VU}_iter${__ITER}_${Date.now()}.pdf`;

    let uploadedCvId = null;
    let fileUrl = null;

    // 1. Upload CV sát trần dung lượng
    group('Upload Near-Limit CV (4.8MB)', () => {
      const start = Date.now();
      const res = uploadCv(BASE_URL, token, PRELOADED_CV_4800KB, filename, 'application/pdf');
      maxSizeUploadDuration.add(Date.now() - start);

      const ok = check(res.response, {
        '[PERF-CV-004] Max size upload status is 201': (r) => r.status === 201,
        '[PERF-CV-004] Max size upload p95 < 4000ms': (r) => r.timings.duration < 4000,
        '[PERF-CV-004] Valid cvId returned for large file': () => res.cvId !== null,
      });

      if (ok) {
        if (__ITER <= 2) {
          console.log(`[PERF-CV-004 VU ${__VU}] Upload 4.8MB SUCCESS: cvId=${res.cvId}`);
        }
        uploadedCvId = res.cvId;
        fileUrl = res.fileUrl;
        maxSizeErrorRate.add(0);
      } else {
        if (__ITER <= 2) {
          console.error(`[PERF-CV-004 VU ${__VU}] Upload 4.8MB FAILED: status=${res.response.status}`);
        }
        maxSizeErrorRate.add(1);
      }
    });

    if (!uploadedCvId) {
      sleep(2);
      return;
    }

    // 2. Nộp đơn kèm CV vừa tải lên
    const jobs = (data && data.availableJobs) || [];
    const targetJobId = jobs.length > 0 ? jobs[(__ITER + __VU) % jobs.length] : '00000000-0000-0000-0000-000000000001';

    group('Submit Application with Max-Size CV', () => {
      const start = Date.now();
      const applyRes = submitApplication(
        BASE_URL,
        token,
        targetJobId,
        uploadedCvId,
        `PERF-CV-004 Max size apply VU ${__VU} iter ${__ITER}`
      );
      maxSizeApplyDuration.add(Date.now() - start);

      const ok = check(applyRes.response, {
        '[PERF-CV-004] Apply responded 201 or 409': (r) => r.status === 201 || r.status === 409,
      });

      if (ok) {
        maxSizeErrorRate.add(0);
      } else {
        maxSizeErrorRate.add(1);
      }
    });

    // 3. Kiểm tra tính nguyên vẹn không bị cắt ngắn (truncate check qua SHA-256 đối chiếu) mỗi 5 iterations
    if (__ITER % 5 === 0) {
      group('Inspect Saved File For Truncation & SHA-256', () => {
        if (!fileUrl) {
          truncateFailureCount.add(1);
          check(null, {
            '[PERF-CV-004] Valid fileUrl returned for inspection': () => false,
          });
          return;
        }

        const dl = downloadFile(fileUrl, token);
        const dlSha = computeSha256(dl.body);
        const isShaMatch = dlSha === PRELOADED_CV_4800KB_SHA;
        const isSizeMatch = dl.sizeBytes === PRELOADED_CV_4800KB.length;

        check(dl.response, {
          '[PERF-CV-004] Download status 200': (r) => r.status === 200,
          '[PERF-CV-004] File not truncated (SHA-256 matches original)': () => isShaMatch,
          '[PERF-CV-004] Exact byte length matches (> 4.7MB)': () => isSizeMatch,
        });

        if (!isShaMatch || !isSizeMatch) {
          truncateFailureCount.add(1);
        }
      });
    }

    sleep(2);
  } catch (err) {
    console.error(`[PERF-CV-004 CRITICAL EXCEPTION] VU ${__VU} iter ${__ITER} crashed:`, err);
    maxSizeErrorRate.add(1);
    sleep(2);
  }
}

export function handleSummary(data) {
  return logTestSummary(data, {
    scenarioName: 'PERF-CV-004 — Tải lên CV sát giới hạn dung lượng (Max Size 5MB)',
    slaP95: 4000,
    slaP99: 6000,
    slaError: 0.01,
  });
}

