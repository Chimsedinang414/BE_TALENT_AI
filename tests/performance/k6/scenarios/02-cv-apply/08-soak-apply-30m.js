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
import { submitApplication, fetchAvailableJobs, downloadFile, getCvDetail } from '../../helpers/application.js';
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
    'cv_soak_apply_cycle_duration{time_bucket:late_stage}': ['p(95)<3000'],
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
    availableJobs = fetchAvailableJobs(BASE_URL, primaryToken, 30);
  }
  return { primaryToken, availableJobs, testStart: Date.now() };
}

export default function (data) {
  try {
    // Tự động làm mới access token mỗi 12 phút qua ensureUserAndGetToken (tránh bị 401 khi chạy 30 phút do JWT backend sống 15m)
    const token = ensureUserAndGetToken(BASE_URL, AUTH_EMAIL, AUTH_PASSWORD, 'Perf Candidate Primary') || data.primaryToken;

    if (!token) {
      soakErrorRate.add(1);
      sleep(3);
      return;
    }

    // Phân tầng thời gian để so sánh hiệu năng đầu (early), giữa (mid), và cuối chu kỳ (late)
    const elapsedMin = (Date.now() - (data.testStart || Date.now())) / 60000;
    const timeBucket = elapsedMin < 10 ? 'early_stage' : (elapsedMin < 20 ? 'mid_stage' : 'late_stage');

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

    // 3. Định kỳ kiểm tra chi tiết CV qua backend profile-service (đo MongoDB & backend, không chỉ tải CDN)
    if (__ITER % 3 === 0) {
      group('Soak: Inspect Saved CV via Backend', () => {
        const detail = getCvDetail(BASE_URL, token, uploadedCvId);
        check(detail.response, {
          '[PERF-CV-008] Backend GET CV status 200': (r) => r.status === 200,
        });
      });
    }

    soakDuration.add(Date.now() - cycleStart, { time_bucket: timeBucket });

    // Think time 3s giữa các vòng lặp soak
    sleep(3);
  } catch (err) {
    console.error(`[PERF-CV-008 CRITICAL EXCEPTION] VU ${__VU} iter ${__ITER} crashed:`, err);
    soakErrorRate.add(1);
    sleep(3);
  }
}

export function handleSummary(data) {
  const totalCompleted = (data && data.metrics && data.metrics.cv_soak_completed_cycles_total)
    ? data.metrics.cv_soak_completed_cycles_total.values.count
    : 0;

  console.log('\n' + '='.repeat(70));
  console.log('  HƯỚNG DẪN GIÁM SÁT HỆ THỐNG & DỌN DẸP DỮ LIỆU — PERF-CV-008 (SOAK 30M)');
  console.log('='.repeat(70));
  console.log(`  * Tổng số chu kỳ nộp hoàn tất trong 30 phút: ${totalCompleted}`);
  console.log(`  * Giám sát tài nguyên máy chủ VPS (tránh rò rỉ RAM / Connection pool):`);
  console.log(`    docker stats --no-stream`);
  console.log(`    df -h /tmp`);
  console.log(`  * Dọn dẹp dữ liệu test trên MongoDB (resumes) và PostgreSQL sau khi chạy:`);
  console.log(`    DELETE FROM applications WHERE cover_letter LIKE 'Soak test application%';`);
  console.log('='.repeat(70) + '\n');

  return logTestSummary(data, {
    scenarioName: `PERF-CV-008 — Kiểm thử độ bền Soak Test (${TEST_DURATION}, 10 VU)`,
    slaP95: 2500,
    slaP99: 4000,
    slaError: 0.01,
  });
}

