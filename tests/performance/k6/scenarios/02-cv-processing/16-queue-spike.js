/**
 * ============================================================
 * Mã kịch bản   : PERF-CV-006
 * Tên kịch bản  : Hiệu năng - Xử lý/đánh giá CV — Spike hàng đợi
 * Độ ưu tiên    : P1
 * Quy trình     :
 *   1. Gửi burst đồng thời 30 yêu cầu nộp & phân tích CV trong vòng 10 giây từ nhiều VU/tài khoản
 *   2. Dừng ngay việc gửi mới (không đẩy thêm tải vào hàng đợi)
 *   3. Giai đoạn Drain: Theo dõi và poll trạng thái cho đến khi toàn bộ 30 task trong queue hoàn tất
 * Kết quả kỳ vọng:
 *   - Mỗi task đều có trạng thái cuối (completed / failed), không bị treo vĩnh viễn (stuck)
 *   - Không mất hoặc trùng lặp job trong hàng đợi Kafka
 *   - Toàn bộ hàng đợi được giải phóng hết (drain) trong thời gian giới hạn được duyệt (< 60s)
 * Điều kiện tiên quyết:
 *   - 30 job là giả định thiết kế
 *   - Kafka broker và AI worker đang chạy ổn định
 * Chạy:
 *   k6 run 16-queue-spike.js
 * ============================================================
 */

import http from 'k6/http';
import { check, sleep } from 'k6';
import { Trend, Rate, Counter } from 'k6/metrics';

import { BASE_URL, AUTH_EMAIL, AUTH_PASSWORD } from '../../config/env.js';
import { getAuthToken } from '../../helpers/auth.js';
import { uploadCv, makeSyntheticPdfBytes } from '../../helpers/cv-upload.js';
import { triggerCvAnalysis, pollTaskResult } from '../../helpers/polling.js';
import { logTestSummary } from '../../helpers/reporter.js';

// Custom metrics
const queueDrainDuration = new Trend('cv_queue_drain_duration_ms', true);
const jobsCompletedCount = new Counter('cv_spike_jobs_completed');
const jobsFailedCount    = new Counter('cv_spike_jobs_failed');

export const options = {
  scenarios: {
    // Phase 1: Gửi 30 request dồn dập (burst 30 requests trong 10s)
    burst_enqueue: {
      executor: 'shared-iterations',
      vus: 30,
      iterations: 30,
      maxDuration: '20s',
    },
  },
  thresholds: {
    // Khi burst: Trigger analysis phải trả 202 Accepted p95 < 2000ms
    http_req_duration: ['p(95)<2000'],
    http_req_failed: ['rate<0.05'],
    checks: ['rate>=0.95'],
  },
};

const SAMPLE_BYTES = makeSyntheticPdfBytes(200 * 1024, 'cv_spike_sample');

export default function () {
  const token = getAuthToken(BASE_URL, AUTH_EMAIL, AUTH_PASSWORD);
  if (!token) return;

  const filename = `spike_cv_vu${__VU}_it${__ITER}.pdf`;

  // 1. Upload nhanh
  const uploadRes = uploadCv(BASE_URL, token, SAMPLE_BYTES, filename, 'application/pdf');
  const uploadOk = check(uploadRes.response, {
    'upload status 201 during spike': (r) => r.status === 201,
    'cvId exists': () => uploadRes.cvId !== null,
  });

  if (!uploadOk || !uploadRes.cvId) {
    jobsFailedCount.add(1);
    return;
  }

  // 2. Trigger analysis (bơm vào Kafka queue)
  const trigger = triggerCvAnalysis(BASE_URL, token, uploadRes.cvId);
  const triggerOk = check(trigger.response, {
    'trigger status 202 Accepted': (r) => r.status === 202,
    'taskId returned': () => trigger.taskId !== null,
  });

  if (!triggerOk || !trigger.taskId) {
    jobsFailedCount.add(1);
    return;
  }

  // 3. Chờ worker tiêu hóa (Drain phase)
  const poll = pollTaskResult(BASE_URL, token, trigger.taskId, {
    maxWaitMs: 60000, // Cho phép tối đa 60s để drain hết 30 job
    intervalMs: 2000,
  });

  queueDrainDuration.add(poll.totalWaitMs);

  if (poll.finalStatus === 'completed') {
    jobsCompletedCount.add(1);
  } else {
    jobsFailedCount.add(1);
  }

  check(poll.response, {
    'job reached terminal status (no lost job)': () =>
      poll.finalStatus === 'completed' || poll.finalStatus === 'failed',
    'queue drained within 60s': () => poll.totalWaitMs <= 60000,
  });
}

export function handleSummary(data) {
  return logTestSummary(data, 'PERF-CV-006', 'Spike hàng đợi (Burst 30 requests trong 10s, theo dõi queue drain)');
}

