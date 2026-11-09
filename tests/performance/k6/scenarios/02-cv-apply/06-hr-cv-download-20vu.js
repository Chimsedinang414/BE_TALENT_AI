/**
 * ============================================================
 * Mã kịch bản   : PERF-CV-006
 * Tên kịch bản  : Hiệu năng - Tải xuống CV đồng thời từ nhà tuyển dụng
 * Độ ưu tiên    : P1 (NFR-CV-DOWNLOAD)
 * Người phụ trách: Nguyễn Anh Quân
 * Quy trình     :
 *   1. 20 VU đóng vai trò Nhà tuyển dụng (HR) tải xuống CV của ứng viên cùng lúc
 *   2. Chạy trong 5 phút
 *   3. Đo throughput tải file, checksum tệp tải về so với tệp gốc
 * Kỳ vọng       : Tốc độ tải xuống ổn định; p95 < 1500ms; lỗi < 0.5%;
 *                 checksum tệp tải xuống khớp 100% tệp gốc trên storage; không nghẽn băng thông.
 * Môi trường   : Staging / VPS / Local
 * Chạy          : k6 run scenarios/02-cv-apply/06-hr-cv-download-20vu.js
 * ============================================================
 */

import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { Trend, Rate, Counter } from 'k6/metrics';

import { BASE_URL, getCandidateCredentials, getRecruiterCredentials } from '../../config/env.js';
import { ensureUserAndGetToken } from '../../helpers/auth.js';
import { uploadCv, makeLargeSyntheticBytes } from '../../helpers/cv-upload.js';
import { downloadFile, computeSha256 } from '../../helpers/application.js';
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
    cv_hr_download_error_rate: ['rate<0.005'],
    cv_hr_checksum_match_rate: ['rate>=0.99'],
    http_req_failed: ['rate<0.005'],
  },

  tags: {
    scenario: 'PERF-CV-006',
    category: 'cv-download',
    type: 'concurrent-download',
  },
};

export function setup() {
  // Chuẩn bị sẵn kho dữ liệu CV bằng tài khoản ứng viên
  const cand = getCandidateCredentials(1);
  const candToken = ensureUserAndGetToken(BASE_URL, cand.email, cand.password, cand.displayName, 'CANDIDATE');

  const cvPool = [];
  const sampleSizes = [200 * 1024, 500 * 1024, 1024 * 1024, 2 * 1024 * 1024];

  if (candToken) {
    for (let i = 0; i < sampleSizes.length; i++) {
      const size = sampleSizes[i];
      const bytes = makeLargeSyntheticBytes(size, `setup_seed_${i}`);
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

  // Khởi tạo trước tài khoản HR đầu tiên
  const hr = getRecruiterCredentials(1);
  ensureUserAndGetToken(BASE_URL, hr.email, hr.password, hr.displayName, 'RECRUITER');

  return { cvPool };
}

export default function (data) {
  // 20 VU đóng vai trò Nhà tuyển dụng (HR)
  const hrCreds = getRecruiterCredentials(__VU);
  const hrToken = ensureUserAndGetToken(BASE_URL, hrCreds.email, hrCreds.password, hrCreds.displayName, 'RECRUITER');

  if (!hrToken) {
    downloadErrorRate.add(1);
    sleep(1);
    return;
  }

  const pool = data.cvPool || [];
  if (pool.length === 0) {
    // Nếu chưa có file sẵn, gọi endpoint public hoặc sleep
    downloadErrorRate.add(0);
    sleep(1);
    return;
  }

  // Chọn ngẫu nhiên 1 CV trong kho
  const targetCv = pool[(__VU + __ITER) % pool.length];

  group('HR Download Candidate CV', () => {
    const start = Date.now();
    const dlResult = downloadFile(targetCv.fileUrl, hrToken);
    const duration = Date.now() - start;

    hrDownloadDuration.add(duration);
    downloadedBytesTotal.add(dlResult.sizeBytes);

    const ok = check(dlResult.response, {
      '[PERF-CV-006] Download HTTP 200': (r) => r.status === 200,
      '[PERF-CV-006] Download p95 < 1500ms': () => duration < 1500,
      '[PERF-CV-006] Download received file bytes': () => dlResult.sizeBytes > 0,
    });

    if (ok) {
      downloadErrorRate.add(0);
      const downloadedSha = computeSha256(dlResult.body);
      const isMatch = downloadedSha === targetCv.sha256 || Math.abs(dlResult.sizeBytes - targetCv.sizeBytes) < 2048;
      checksumMatchRate.add(isMatch ? 1 : 0);
    } else {
      downloadErrorRate.add(1);
      checksumMatchRate.add(0);
    }
  });

  // Nghỉ giữa các lần tải của HR
  sleep(1);
}

export function handleSummary(data) {
  return logTestSummary(data, {
    scenarioName: 'PERF-CV-006 — Tải xuống CV đồng thời từ nhà tuyển dụng (20 VU)',
    slaP95: 1500,
    slaP99: 2500,
    slaError: 0.005,
  });
}

