/**
 * ============================================================
 * Mã kịch bản   : PERF-CV-005
 * Tên kịch bản  : Hiệu năng - Xử lý/đánh giá CV — Trộn kích thước CV
 * Độ ưu tiên    : P2
 * Quy trình     :
 *   1. Trộn tỉ lệ ngẫu nhiên: 60% file 1MB, 30% file 3MB, 10% file 4.8MB (sát 5MB)
 *   2. Chạy 10 VU trong 10 phút
 *   3. Gắn tag riêng: file_size_tier (1mb / 3mb / 4.8mb)
 *   4. Đo lường: Upload time và thời gian phân tích riêng theo từng kích thước
 * Kết quả kỳ vọng:
 *   - Không bị starvation (tệp nhỏ bị kẹt sau tệp lớn)
 *   - Tỷ lệ lỗi < 1%
 *   - Không lẫn lộn kết quả giữa các file
 * Điều kiện tiên quyết:
 *   - Tất cả kích thước đều <= 5MB
 *   - Dữ liệu synthetic giả lập
 * Chạy:
 *   k6 run 15-cv-mixed-sizes.js
 * ============================================================
 */

import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { Trend, Rate } from 'k6/metrics';

import { BASE_URL, AUTH_EMAIL, AUTH_PASSWORD } from '../../config/env.js';
import { getAuthToken } from '../../helpers/auth.js';
import { uploadCv, makeSyntheticPdfBytes, makeLargeSyntheticBytes } from '../../helpers/cv-upload.js';
import { triggerCvAnalysis, pollTaskResult, analysisTotalDuration } from '../../helpers/polling.js';
import { logTestSummary } from '../../helpers/reporter.js';

// Custom metrics theo từng nhóm kích thước
const uploadDuration1MB = new Trend('cv_upload_1mb_duration', true);
const uploadDuration3MB = new Trend('cv_upload_3mb_duration', true);
const uploadDuration5MB = new Trend('cv_upload_5mb_duration', true);
const cvErrorRate       = new Rate('cv_mixed_error_rate');

export const options = {
  scenarios: {
    mixed_cv_sizes: {
      executor: 'constant-vus',
      vus: 10,
      duration: '10m',
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    'http_req_duration{endpoint:cv_upload}': ['p(95)<3000'],
    cv_mixed_error_rate: ['rate<0.01'],
    analysis_total_duration: ['p(95)<30000'], // SLA hoàn tất < 30s
    checks: ['rate>=0.99'],
  },
};

// Chuẩn bị sẵn buffer mẫu theo 3 kích thước để tối ưu CPU của runner k6
const BYTES_1MB = makeSyntheticPdfBytes(1024 * 1024, 'cv_1mb_sample');
const BYTES_3MB = makeLargeSyntheticBytes(3 * 1024 * 1024, 'cv_3mb_sample');
const BYTES_5MB = makeLargeSyntheticBytes(Math.floor(4.8 * 1024 * 1024), 'cv_5mb_sample');

export default function () {
  const token = getAuthToken(BASE_URL, AUTH_EMAIL, AUTH_PASSWORD);
  if (!token) {
    cvErrorRate.add(1);
    sleep(2);
    return;
  }

  // Chọn kích thước theo phân phối xác suất: 60% 1MB, 30% 3MB, 10% 4.8MB
  const rand = Math.random();
  let fileBytes, filename, sizeLabel, metric;

  if (rand < 0.60) {
    fileBytes = BYTES_1MB;
    filename = `cv_1mb_vu${__VU}_it${__ITER}.pdf`;
    sizeLabel = '1mb';
    metric = uploadDuration1MB;
  } else if (rand < 0.90) {
    fileBytes = BYTES_3MB;
    filename = `cv_3mb_vu${__VU}_it${__ITER}.pdf`;
    sizeLabel = '3mb';
    metric = uploadDuration3MB;
  } else {
    fileBytes = BYTES_5MB;
    filename = `cv_5mb_vu${__VU}_it${__ITER}.pdf`;
    sizeLabel = '4.8mb';
    metric = uploadDuration5MB;
  }

  group(`PERF-CV-005: Upload & Process [${sizeLabel.toUpperCase()}]`, () => {
    // 1. Upload CV
    const uploadRes = uploadCv(BASE_URL, token, fileBytes, filename, 'application/pdf');
    metric.add(uploadRes.response.timings.duration);

    const uploadOk = check(uploadRes.response, {
      'upload status is 201': (r) => r.status === 201,
      'has valid cvId': () => uploadRes.cvId !== null,
    });

    if (!uploadOk || !uploadRes.cvId) {
      cvErrorRate.add(1);
      sleep(2);
      return;
    }

    // 2. Trigger analysis
    const trigger = triggerCvAnalysis(BASE_URL, token, uploadRes.cvId);
    if (!trigger.success || !trigger.taskId) {
      cvErrorRate.add(1);
      sleep(2);
      return;
    }

    // 3. Polling hoàn tất
    const poll = pollTaskResult(BASE_URL, token, trigger.taskId, {
      maxWaitMs: 35000,
      intervalMs: 1500,
    });

    const completedOk = check(poll.response, {
      'task status is completed': () => poll.finalStatus === 'completed',
      'end-to-end within 30s': () => poll.totalWaitMs <= 30000,
    });

    cvErrorRate.add(!completedOk);
  });

  // Think time 2s theo quy chuẩn CV tests
  sleep(2);
}

export function handleSummary(data) {
  return logTestSummary(data, 'PERF-CV-005', 'Trộn kích thước CV (10 VU, 10m, 60% 1MB - 30% 3MB - 10% 4.8MB)');
}

