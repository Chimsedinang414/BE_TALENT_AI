/**
 * ============================================================
 * Mã kịch bản   : PERF-CV-009
 * Tên kịch bản  : Hiệu năng - Xử lý/đánh giá CV — AI trả 429/503
 * Độ ưu tiên    : P1
 * Quy trình     :
 *   1. Giả lập / Stub 20% phản hồi từ nhà cung cấp AI trả về mã 429 (Too Many Requests) hoặc 503 (Service Unavailable)
 *   2. Chạy 5 VU trong 5 phút
 *   3. Quan sát cơ chế Retry & Exponential Backoff của worker xử lý Kafka
 *   4. Khôi phục stub và theo dõi hàng đợi hồi phục
 * Kết quả kỳ vọng:
 *   - Worker tự động retry có khoảng lùi thời gian (Exponential Backoff), không gây bão retry (Retry Storm)
 *   - Không làm sập worker hoặc nghẽn hàng đợi vĩnh viễn
 *   - Các job bị lỗi tạm thời được khôi phục thành công sau khi stub trở lại bình thường
 * Điều kiện tiên quyết:
 *   - Đây là bài test độ bền bỉ & tự phục hồi (Resilience Test)
 *   - LƯU Ý: KHÔNG áp dụng ngưỡng lỗi < 1% cho giai đoạn này vì đang chủ động tiêm 20% lỗi nhân tạo!
 * Chạy:
 *   k6 run 19-ai-rate-limit-429.js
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

// Custom metrics cho resilience test
const resilienceTaskDuration = new Trend('resilience_429_task_duration_ms', true);
const retriedTasksCounter    = new Counter('resilience_tasks_retried_and_recovered');
const permanentFailures      = new Counter('resilience_permanent_failures');

export const options = {
  scenarios: {
    ai_rate_limit_injection: {
      executor: 'constant-vus',
      vus: 5,
      duration: '5m',
    },
  },
  thresholds: {
    // Không áp ngưỡng error rate thông thường vì chủ động tiêm 20% lỗi
    http_req_failed: ['rate<0.30'], // Cho phép tỷ lệ lỗi lên tới 30% trong bài test tiêm lỗi
    checks: ['rate>=0.75'],
  },
};

const SAMPLE_BYTES = makeSyntheticPdfBytes(200 * 1024, 'cv_rate_limit_sample');

export default function () {
  const token = getAuthToken(BASE_URL, AUTH_EMAIL, AUTH_PASSWORD);
  if (!token) {
    sleep(2);
    return;
  }

  const filename = `resilience_429_vu${__VU}_it${__ITER}.pdf`;

  // 1. Upload CV
  const uploadRes = uploadCv(BASE_URL, token, SAMPLE_BYTES, filename, 'application/pdf');
  if (!uploadRes.cvId) {
    sleep(2);
    return;
  }

  // 2. Trigger analysis
  const trigger = triggerCvAnalysis(BASE_URL, token, uploadRes.cvId);
  if (!trigger.taskId) {
    sleep(2);
    return;
  }

  // 3. Polling (chờ worker retry khi gặp 429/503)
  const poll = pollTaskResult(BASE_URL, token, trigger.taskId, {
    maxWaitMs: 50000, // Cung cấp thời gian đủ cho các bước retry backoff
    intervalMs: 2500,
  });

  resilienceTaskDuration.add(poll.totalWaitMs);

  if (poll.finalStatus === 'completed') {
    retriedTasksCounter.add(1);
  } else if (poll.finalStatus === 'failed') {
    permanentFailures.add(1);
  }

  check(poll.response, {
    'task terminated clearly (completed or marked failed, no hanging)': () =>
      poll.finalStatus === 'completed' || poll.finalStatus === 'failed',
    'system did not crash with 500 on client side': (r) => r.status === 200,
  });

  // Think time 2s
  sleep(2);
}

export function handleSummary(data) {
  return logTestSummary(data, 'PERF-CV-009', 'AI trả 429/503 (5 VU, 5m, tiêm 20% lỗi, kiểm tra Retry Backoff)');
}

