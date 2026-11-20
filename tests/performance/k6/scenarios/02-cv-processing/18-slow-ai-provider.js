/**
 * ============================================================
 * Mã kịch bản   : PERF-CV-008
 * Tên kịch bản  : Hiệu năng - Xử lý/đánh giá CV — Nhà cung cấp AI chậm
 * Độ ưu tiên    : P1
 * Quy trình     :
 *   1. Giả lập / Stub dịch vụ AI bên ngoài có độ trễ cao (delay 10s hoặc 30s)
 *   2. Chạy 5 VU trong 5 phút
 *   3. Đo lường: Cơ chế timeout của worker, số lần retry và trạng thái cuối của task
 * Kết quả kỳ vọng:
 *   - Hệ thống không bị treo hoặc giữ kết nối HTTP vô hạn
 *   - Cơ chế timeout và retry hữu hạn (không sinh ra tác vụ nhân đôi / duplicated jobs)
 *   - Client polling nhận được trạng thái rõ ràng (processing hoặc timeout gracefully)
 * Điều kiện tiên quyết:
 *   - Sử dụng AI mock / stub server (ví dụ WireMock hoặc delay config trong AI service)
 *   - LƯU Ý QUAN TRỌNG: Đây là bài test độ bền bỉ (Resilience Test), KHÔNG dùng để kết luận
 *     hiệu năng của mô hình AI thật trong môi trường production.
 * Chạy:
 *   k6 run 18-slow-ai-provider.js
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

// Custom metrics cho AI chậm
const slowAiTotalWaitDuration = new Trend('slow_ai_task_total_wait_ms', true);
const gracefulTimeoutCounter   = new Counter('slow_ai_graceful_timeouts');
const completedSlowTasksCount  = new Counter('slow_ai_completed_tasks');

export const options = {
  scenarios: {
    slow_ai_provider: {
      executor: 'constant-vus',
      vus: 5,
      duration: '5m',
    },
  },
  thresholds: {
    // Không áp ngưỡng thời gian hoàn tất bình thường vì đây là bài test tiêm delay nhân tạo
    http_req_failed: ['rate<0.10'], // Cho phép tỷ lệ lỗi cao hơn khi mô phỏng timeout
    checks: ['rate>=0.90'],
  },
};

const SAMPLE_BYTES = makeSyntheticPdfBytes(300 * 1024, 'cv_slow_ai_sample');

export default function () {
  const token = getAuthToken(BASE_URL, AUTH_EMAIL, AUTH_PASSWORD);
  if (!token) {
    sleep(2);
    return;
  }

  const filename = `slow_ai_vu${__VU}_it${__ITER}.pdf`;

  // 1. Upload CV
  const uploadRes = uploadCv(BASE_URL, token, SAMPLE_BYTES, filename, 'application/pdf');
  if (!uploadRes.cvId) {
    sleep(2);
    return;
  }

  // 2. Trigger phân tích (AI bên dưới sẽ xử lý rất chậm)
  const trigger = triggerCvAnalysis(BASE_URL, token, uploadRes.cvId);
  if (!trigger.taskId) {
    sleep(2);
    return;
  }

  // 3. Polling với thời gian chờ dài hơn (tối đa 45s để quan sát hành vi timeout của hệ thống)
  const poll = pollTaskResult(BASE_URL, token, trigger.taskId, {
    maxWaitMs: 45000,
    intervalMs: 3000,
  });

  slowAiTotalWaitDuration.add(poll.totalWaitMs);

  const terminalStateReached = poll.finalStatus === 'completed' || poll.finalStatus === 'failed';

  if (poll.finalStatus === 'completed') {
    completedSlowTasksCount.add(1);
  } else if (poll.finalStatus === 'failed') {
    gracefulTimeoutCounter.add(1);
  }

  check(poll.response, {
    'task does not hang indefinitely (reaches terminal state)': () => terminalStateReached,
    'handled gracefully without 500 error': (r) => r.status === 200,
  });

  // Think time 2s
  sleep(2);
}

export function handleSummary(data) {
  return logTestSummary(data, 'PERF-CV-008', 'Nhà cung cấp AI chậm (5 VU, 5m, delay stub 10s-30s)');
}

