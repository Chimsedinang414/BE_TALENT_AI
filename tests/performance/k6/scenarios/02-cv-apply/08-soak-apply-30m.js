/**
 * ============================================================
 * Mã kịch bản   : PERF-CV-008
 * Tên kịch bản  : Hiệu năng - Kiểm thử độ bền (Soak Test) tải file & nộp đơn
 * Độ ưu tiên    : P2 (NFR-CV-SOAK)
 * Người phụ trách: Nguyễn Anh Quân
 * Quy trình     :
 *   1. Duy trì liên tục 10 VU nộp hồ sơ và tải CV trong 30 phút
 *   2. Giám sát rò rỉ bộ nhớ (leak RAM), dung lượng ổ đĩa tạm (tmp storage), DB connection
 *   3. So sánh hiệu năng đầu/cuối chu kỳ
 * Kỳ vọng       : Mức chiếm dụng tài nguyên không tăng tuyến tính; không rò rỉ tài nguyên;
 *                 p95 < 2500ms và tỷ lệ lỗi duy trì ổn định suốt quá trình chạy.
 * Môi trường   : Staging / VPS / Local
 * Chạy          : k6 run scenarios/02-cv-apply/08-soak-apply-30m.js
 *                  (Có thể chỉnh thời gian: k6 run --env SOAK_DURATION=10m ...)
 * ============================================================
 */

import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { Trend, Rate, Counter } from 'k6/metrics';

import { BASE_URL, AUTH_EMAIL, AUTH_PASSWORD, TEST_JOB_ID, getCandidateCredentials } from '../../config/env.js';
import { ensureUserAndGetToken } from '../../helpers/auth.js';
import { uploadCv, makeSyntheticPdfBytes, makeLargeSyntheticBytes } from '../../helpers/cv-upload.js';
import { submitApplication, fetchAvailableJobs, downloadFile } from '../../helpers/application.js';
import { cvApplySoakThresholds } from '../../config/thresholds.js';
import { logTestSummary } from '../../helpers/reporter.js';

const soakDuration = new Trend('cv_soak_apply_cycle_duration', true);
const soakErrorRate = new Rate('cv_soak_error_rate');
const soakCompletedCycles = new Counter('cv_soak_completed_cycles_total');

// Khởi tạo tệp CV 500KB tại Init Context (0ms overhead trong iteration suốt 30m)
const PRELOADED_CV_500KB = makeSyntheticPdfBytes(500 * 1024, 'soak_500kb');

const TEST_DURATION = __ENV.SOAK_DURATION || '30m';

export const options = {
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  vus: 10,
  duration: TEST_DURATION,

  thresholds: {
    ...cvApplySoakThresholds,
    cv_soak_apply_cycle_duration: ['p(95)<2500'],
    cv_soak_error_rate: ['rate<0.01'],
    http_req_failed: ['rate<0.01'],
    'http_reqs{endpoint:cv_upload}': ['count>10'],
    'http_reqs{endpoint:application_submit}': ['count>10'],
    http_reqs: ['count>20'],
  },

  tags: {
    scenario: 'PERF-CV-008',
    category: 'cv-apply',
    type: 'soak',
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

  let availableJobs = [];
  if (TEST_JOB_ID) {
    availableJobs = [TEST_JOB_ID];
  } else if (primaryToken) {
    availableJobs = fetchAvailableJobs(BASE_URL, primaryToken, 15);
  }
  return { primaryToken, availableJobs };
}

export default function (data) {
  try {
    const token = data && data.primaryToken;

    if (!token) {
      soakErrorRate.add(1);
      sleep(3);
      return;
    }

    const cycleStart = Date.now();

    // 1. Upload CV 500KB (dùng payload đã nạp sẵn tại Init Context, 0ms overhead)
    const filename = `soak_vu${__VU}_iter${__ITER}_${Date.now()}.pdf`;

    let uploadedCvId = null;
    let fileUrl = null;

    group('Soak: Upload CV (500KB)', () => {
      const res = uploadCv(BASE_URL, token, PRELOADED_CV_500KB, filename, 'application/pdf');
      if (res.cvId) {
        uploadedCvId = res.cvId;
        fileUrl = res.fileUrl;
      }
    });

    if (!uploadedCvId) {
      soakErrorRate.add(1);
      sleep(3);
      return;
    }

    // 2. Submit application
    const jobs = (data && data.availableJobs) || [];
    const targetJobId = jobs.length > 0 ? jobs[(__ITER + __VU) % jobs.length] : '00000000-0000-0000-0000-000000000001';

    group('Soak: Submit Application', () => {
      const applyRes = submitApplication(
        BASE_URL,
        token,
        targetJobId,
        uploadedCvId,
        `Soak test application VU ${__VU} iter ${__ITER}`
      );

      const ok = check(applyRes.response, {
        '[PERF-CV-008] Apply status 201 or 409': (r) => r.status === 201 || r.status === 409,
      });

      if (ok) {
        soakErrorRate.add(0);
        soakCompletedCycles.add(1);
      } else {
        soakErrorRate.add(1);
      }
    });

    // 3. Định kỳ tải xuống CV đã lưu để kiểm tra bộ lưu trữ & cache
    if (fileUrl && __ITER % 3 === 0) {
      group('Soak: Download Saved CV', () => {
        const dl = downloadFile(fileUrl, token);
        check(dl.response, {
          '[PERF-CV-008] Download status 200': (r) => r.status === 200,
        });
      });
    }

    soakDuration.add(Date.now() - cycleStart);

    // Think time 3s giữa các vòng lặp soak
    sleep(3);
  } catch (err) {
    console.error(`[PERF-CV-008 CRITICAL EXCEPTION] VU ${__VU} iter ${__ITER} crashed:`, err);
    soakErrorRate.add(1);
    sleep(3);
  }
}

export function handleSummary(data) {
  return logTestSummary(data, {
    scenarioName: `PERF-CV-008 — Kiểm thử độ bền Soak Test (${TEST_DURATION}, 10 VU)`,
    slaP95: 2500,
    slaP99: 4000,
    slaError: 0.01,
  });
}

