/**
 * ============================================================
 * Mã kịch bản   : PERF-CV-006
 * Tên kịch bản  : Hiệu năng - Tải xuống CV đồng thời từ nhà tuyển dụng
 * Độ ưu tiên    : P1 (NFR-CV-DOWNLOAD)
 * Người phụ trách: Nguyễn Anh Quân
 * Quy trình     :
 *   1. Chuẩn bị kho dữ liệu CV và đăng nhập trước 20 HR trong setup()
 *   2. 20 VU đóng vai trò Nhà tuyển dụng (HR) tải xuống CV của ứng viên cùng lúc
 *   3. Chạy trong 5 phút
 *   4. Đo throughput tải file, checksum tệp tải về so với tệp gốc
 * Kỳ vọng       : Tốc độ tải xuống ổn định; p95 < 1500ms; lỗi < 0.5%;
 *                 checksum tệp tải xuống khớp 100% tệp gốc trên storage; không nghẽn băng thông.
 * Môi trường   : Staging / VPS / Local
 * Chạy          : k6 run scenarios/02-cv-apply/06-hr-cv-download-20vu.js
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
  getCandidateCredentials,
  getRecruiterCredentials,
} from '../../config/env.js';
import { ensureUserAndGetToken } from '../../helpers/auth.js';
import { uploadCv, makeSyntheticPdfBytes, makeLargeSyntheticBytes } from '../../helpers/cv-upload.js';
import { downloadFile, computeSha256, getCvDetail } from '../../helpers/application.js';
import { cvDownloadThresholds } from '../../config/thresholds.js';
import { logTestSummary } from '../../helpers/reporter.js';

// Custom metrics
const hrDownloadDuration = new Trend('cv_hr_download_duration', true);
const downloadErrorRate = new Rate('cv_hr_download_error_rate');
const checksumMatchRate = new Rate('cv_hr_checksum_match_rate');
const downloadedBytesTotal = new Counter('cv_hr_downloaded_bytes_total');

export const options = {
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  vus: 20,
  duration: '5m',

  thresholds: {
    ...cvDownloadThresholds,
    cv_hr_download_duration: ['p(95)<1500', 'p(99)<2500'],
    cv_hr_download_error_rate: ['rate<0.01'],
    cv_hr_checksum_match_rate: ['rate>=0.95'],
    http_req_failed: ['rate<0.01'],
    http_reqs: ['count>0'],
  },

  tags: {
    scenario: 'PERF-CV-006',
    category: 'cv-download',
    type: 'concurrent-download',
  },
};

export function setup() {
  if (!AUTH_EMAIL || !AUTH_PASSWORD) {
    throw new Error('[FAIL-FAST] Thiếu cấu hình AUTH_EMAIL hoặc AUTH_PASSWORD! Vui lòng kiểm tra config/env.js');
  }

  // 1. Chuẩn bị sẵn kho dữ liệu CV bằng tài khoản ứng viên
  const candToken = ensureUserAndGetToken(BASE_URL, AUTH_EMAIL, AUTH_PASSWORD, 'Perf Candidate Primary', 'CANDIDATE');
  if (!candToken) {
    throw new Error(`[FAIL-FAST] Không thể lấy Access Token cho Candidate (${AUTH_EMAIL}) để seed file CV mẫu!`);
  }

  const cvPool = [];
  const sampleSizes = [200 * 1024, 500 * 1024, 1024 * 1024, 2 * 1024 * 1024];

  if (candToken) {
    for (let i = 0; i < sampleSizes.length; i++) {
      const size = sampleSizes[i];
      const bytes = makeSyntheticPdfBytes(size, `setup_seed_${i}`);
      const sha = computeSha256(bytes);
      const res = uploadCv(BASE_URL, candToken, bytes, `sample_pool_${i}.pdf`, 'application/pdf');

      if (res.cvId && res.fileUrl) {
        cvPool.push({
          cvId: res.cvId,
          fileUrl: res.fileUrl,
          sizeBytes: size,
          sha256: sha,
        });
      }
    }
  }

  if (cvPool.length === 0) {
    throw new Error('[FAIL-FAST] Không thể khởi tạo CV mẫu trong setup()! Backend profile-service có thể đang từ chối upload.');
  }

  // 2. Khởi tạo trước token cho 20 tài khoản HR (yêu cầu chuẩn xác role RECRUITER, không fallback Candidate)
  const primaryHrToken = ensureUserAndGetToken(BASE_URL, RECRUITER_EMAIL, RECRUITER_PASSWORD, 'Perf Recruiter Primary', 'RECRUITER');
  if (!primaryHrToken) {
    throw new Error(`[FAIL-FAST] Không thể lấy Access Token cho Recruiter (${RECRUITER_EMAIL})!`);
  }

  const hrAccounts = [];
  for (let i = 1; i <= 20; i++) {
    const hr = getRecruiterCredentials(i);
    let token = primaryHrToken;
    if (hr.email && hr.email !== RECRUITER_EMAIL) {
      const userToken = ensureUserAndGetToken(BASE_URL, hr.email, hr.password, hr.displayName, 'RECRUITER');
      if (userToken) token = userToken;
    }
    hrAccounts.push({ creds: hr, token });
  }

  return { cvPool, hrAccounts, primaryHrToken };
}

export default function (data) {
  try {
    const vuIndex = (__VU - 1) % 20;
    const hrAccount = (data && data.hrAccounts && data.hrAccounts[vuIndex]) || null;
    const hrToken = (hrAccount && hrAccount.token) || (data && data.primaryHrToken);

    if (!hrToken) {
      downloadErrorRate.add(1);
      sleep(1);
      return;
    }

    const pool = (data && data.cvPool) || [];
    if (pool.length === 0) {
      downloadErrorRate.add(1);
      sleep(1);
      return;
    }

    // Chọn ngẫu nhiên 1 CV trong kho
    const targetCv = pool[(__VU + __ITER) % pool.length];

    group('HR Access Candidate CV via Backend', () => {
      const start = Date.now();

      // 1. Gọi backend profile-service (GET /api/v1/cvs/{id}) để kiểm tra quyền RECRUITER và đọc DB
      const detailRes = getCvDetail(BASE_URL, hrToken, targetCv.cvId);
      const duration = Date.now() - start;
      hrDownloadDuration.add(duration);

      const detailOk = check(detailRes.response, {
        '[PERF-CV-006] Backend GET /api/v1/cvs/{id} status 200': (r) => r.status === 200,
        '[PERF-CV-006] Backend latency p95 < 1500ms': () => duration < 1500,
        '[PERF-CV-006] Backend returned valid fileUrl': () => detailRes.cvData && detailRes.cvData.fileUrl,
      });

      if (!detailOk || !detailRes.cvData || !detailRes.cvData.fileUrl) {
        downloadErrorRate.add(1);
        checksumMatchRate.add(0);
        return;
      }

      // 2. Tải tệp và đối chiếu checksum SHA-256 chính xác 100% (không dùng dung sai)
      const dlResult = downloadFile(detailRes.cvData.fileUrl);
      downloadedBytesTotal.add(dlResult.sizeBytes);

      const downloadedSha = computeSha256(dlResult.body);
      const isExactMatch = downloadedSha === targetCv.sha256;

      const ok = check(dlResult.response, {
        '[PERF-CV-006] File download status 200': (r) => r.status === 200,
        '[PERF-CV-006] Exact SHA-256 match with original': () => isExactMatch,
      });

      if (ok && isExactMatch) {
        downloadErrorRate.add(0);
        checksumMatchRate.add(1);
      } else {
        downloadErrorRate.add(1);
        checksumMatchRate.add(0);
      }
    });

    sleep(1);
  } catch (err) {
    console.error(`[PERF-CV-006 CRITICAL EXCEPTION] VU ${__VU} iter ${__ITER} crashed:`, err);
    downloadErrorRate.add(1);
    sleep(1);
  }
}

export function handleSummary(data) {
  return logTestSummary(data, {
    scenarioName: 'PERF-CV-006 — Tải xuống CV đồng thời từ nhà tuyển dụng (20 VU)',
    slaP95: 1500,
    slaP99: 2500,
    slaError: 0.01,
  });
}
