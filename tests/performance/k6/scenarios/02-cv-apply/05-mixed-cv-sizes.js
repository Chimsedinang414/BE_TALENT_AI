/**
 * ============================================================
 * Mã kịch bản   : PERF-CV-005
 * Tên kịch bản  : Hiệu năng - Tải lên CV hỗn hợp đa kích thước và định dạng
 * Độ ưu tiên    : P2 (NFR-CV-UPLOAD)
 * Người phụ trách: Nguyễn Anh Quân
 * Quy trình     :
 *   1. Chạy 15 VU trong 10 phút với tỷ lệ tải hỗn hợp:
 *      - 60% PDF 500KB
 *      - 30% PDF 2MB
 *      - 10% DOCX 4MB
 *   2. Nộp đơn đồng thời
 *   3. Thống kê độ trễ và tính toàn vẹn theo từng nhóm kích thước
 * Kỳ vọng       : Không hiện tượng starvation đối với tệp nhỏ; p95 toàn luồng < 3000ms;
 *                 lỗi < 1%; tất cả các định dạng tệp tải về/mở lại bình thường.
 * Môi trường   : Staging / VPS / Local
 * Chạy          : k6 run scenarios/02-cv-apply/05-mixed-cv-sizes.js
 * ============================================================
 */

import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { Trend, Rate } from 'k6/metrics';

import { BASE_URL, AUTH_EMAIL, AUTH_PASSWORD, TEST_JOB_ID, getCandidateCredentials } from '../../config/env.js';
import { ensureUserAndGetToken } from '../../helpers/auth.js';
import {
  uploadCv,
  makeSyntheticPdfBytes,
  makeLargeSyntheticBytes,
  makeSyntheticDocxBytes,
} from '../../helpers/cv-upload.js';
import { submitApplication, fetchAvailableJobs } from '../../helpers/application.js';
import { cvApplyMixedSizesThresholds } from '../../config/thresholds.js';
import { logTestSummary } from '../../helpers/reporter.js';

// Custom metrics theo từng nhóm kích thước & định dạng
const pdf500kbDuration = new Trend('cv_mixed_pdf_500kb_duration', true);
const pdf2mbDuration = new Trend('cv_mixed_pdf_2mb_duration', true);
const docx4mbDuration = new Trend('cv_mixed_docx_4mb_duration', true);
const overallMixedErrorRate = new Rate('cv_mixed_error_rate');

// Khởi tạo trước các payload hỗn hợp tại Init Context (0ms overhead trong iteration)
const PRELOADED_PDF_500KB = makeSyntheticPdfBytes(500 * 1024, 'mix_pdf_500kb');
const PRELOADED_PDF_2MB = makeSyntheticPdfBytes(2 * 1024 * 1024, 'mix_pdf_2mb');
const PRELOADED_DOCX_4MB = makeSyntheticDocxBytes(4 * 1024 * 1024, 'mix_docx_4mb');

export const options = {
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  stages: [
    { duration: '1m', target: 15 },  // Ramp-up 15 VU
    { duration: '10m', target: 15 }, // Duy trì 10 phút
    { duration: '1m', target: 0 },   // Ramp-down
  ],

  thresholds: {
    ...cvApplyMixedSizesThresholds,
    // Tệp nhỏ không bị starvation: p95 < 1500ms
    cv_mixed_pdf_500kb_duration: ['p(95)<1500'],
    cv_mixed_pdf_2mb_duration: ['p(95)<2500'],
    cv_mixed_docx_4mb_duration: ['p(95)<4000'],
    cv_mixed_error_rate: ['rate<0.01'],
    http_req_failed: ['rate<0.01'],
    'http_reqs{endpoint:cv_upload}': ['count>10'],
    'http_reqs{endpoint:application_submit}': ['count>10'],
    http_reqs: ['count>20'],
  },

  tags: {
    scenario: 'PERF-CV-005',
    category: 'cv-apply',
    type: 'mixed-sizes',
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
    availableJobs = fetchAvailableJobs(BASE_URL, primaryToken, 15);
  }
  return { primaryToken, availableJobs };
}

export default function (data) {
  try {
    const token = data && data.primaryToken;

    if (!token) {
      overallMixedErrorRate.add(1);
      sleep(2);
      return;
    }

    // Tỷ lệ phân bổ tải (sử dụng payload đã nạp sẵn ở Init Context, 0ms overhead):
    // 60% PDF 500KB (rand < 0.60)
    // 30% PDF 2MB (0.60 <= rand < 0.90)
    // 10% DOCX 4MB (rand >= 0.90)
    const rand = Math.random();
    let fileBytes;
    let filename;
    let contentType;
    let groupType;

    if (rand < 0.60) {
      groupType = 'pdf_500kb';
      filename = `cv_mixed_500kb_vu${__VU}_${__ITER}_${Date.now()}.pdf`;
      contentType = 'application/pdf';
      fileBytes = PRELOADED_PDF_500KB;
    } else if (rand < 0.90) {
      groupType = 'pdf_2mb';
      filename = `cv_mixed_2mb_vu${__VU}_${__ITER}_${Date.now()}.pdf`;
      contentType = 'application/pdf';
      fileBytes = PRELOADED_PDF_2MB;
    } else {
      groupType = 'docx_4mb';
      filename = `cv_mixed_4mb_vu${__VU}_${__ITER}_${Date.now()}.docx`;
      contentType = 'application/vnd.openxmlformats-officedocument.wordprocessingml.document';
      fileBytes = PRELOADED_DOCX_4MB;
    }

    let uploadedCvId = null;
    let fileUrl = null;

    group(`Upload CV (${groupType})`, () => {
      const start = Date.now();
      const res = uploadCv(BASE_URL, token, fileBytes, filename, contentType);
      const duration = Date.now() - start;

      if (groupType === 'pdf_500kb') pdf500kbDuration.add(duration);
      else if (groupType === 'pdf_2mb') pdf2mbDuration.add(duration);
      else docx4mbDuration.add(duration);

      const ok = check(res.response, {
        '[PERF-CV-005] Upload status 201': (r) => r.status === 201,
        '[PERF-CV-005] Upload valid cvId': () => res.cvId !== null,
      });

      if (ok) {
        uploadedCvId = res.cvId;
        fileUrl = res.fileUrl;
        if (__ITER <= 2) {
          console.log(`[PERF-CV-005 VU ${__VU}] Upload ${groupType} SUCCESS: cvId=${res.cvId}`);
        }
      } else {
        if (__ITER <= 2) {
          console.error(`[PERF-CV-005 VU ${__VU}] Upload ${groupType} FAILED: status=${res.response.status}`);
        }
        overallMixedErrorRate.add(1);
      }
    });

    if (!uploadedCvId) {
      sleep(1.5);
      return;
    }

    // 2. Nộp đơn đồng thời
    const jobs = (data && data.availableJobs) || [];
    const targetJobId = jobs.length > 0 ? jobs[(__ITER + __VU) % jobs.length] : '00000000-0000-0000-0000-000000000001';

    group(`Submit Application (${groupType})`, () => {
      const applyRes = submitApplication(
        BASE_URL,
        token,
        targetJobId,
        uploadedCvId,
        `PERF-CV-005 mixed size ${groupType} application`
      );

      const ok = check(applyRes.response, {
        '[PERF-CV-005] Apply status 201 or 409': (r) => r.status === 201 || r.status === 409,
      });

      overallMixedErrorRate.add(ok ? 0 : 1);
    });

    // 3. Tải về và xác thực tính toàn vẹn (đáp ứng tiêu chí "tải về/mở lại bình thường")
    if (__ITER % 5 === 0 && fileUrl) {
      group(`Download & Verify Saved CV (${groupType})`, () => {
        const dl = downloadFile(fileUrl, token);
        const okDl = check(dl.response, {
          '[PERF-CV-005] Download status 200': (r) => r.status === 200,
          '[PERF-CV-005] Downloaded file size > 0': () => dl.sizeBytes > 0,
        });

        if (!okDl) {
          overallMixedErrorRate.add(1);
        }
      });
    }

    sleep(1.5);
  } catch (err) {
    console.error(`[PERF-CV-005 CRITICAL EXCEPTION] VU ${__VU} iter ${__ITER} crashed:`, err);
    overallMixedErrorRate.add(1);
    sleep(1.5);
  }
}

export function handleSummary(data) {
  return logTestSummary(data, {
    scenarioName: 'PERF-CV-005 — Tải lên CV hỗn hợp đa kích thước và định dạng (15 VU)',
    slaP95: 3000,
    slaP99: 5000,
    slaError: 0.01,
  });
}

