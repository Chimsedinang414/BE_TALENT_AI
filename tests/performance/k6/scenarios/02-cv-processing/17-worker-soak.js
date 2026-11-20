/**
 * ============================================================
 * Mã kịch bản   : PERF-CV-007
 * Tên kịch bản  : Hiệu năng - Xử lý/đánh giá CV — Soak worker
 * Độ ưu tiên    : P2
 * Quy trình     :
 *   1. Giữ tải liên tục ở mức 5 VU trong vòng 30 phút
 *   2. Mỗi VU gửi CV, trigger phân tích, chờ hoàn tất, nghỉ 5 giây rồi lặp lại
 *   3. Theo dõi mức tiêu thụ RAM, số lần worker restart và file tạm trong /tmp
 *   4. Chờ toàn bộ queue hoàn tất sau khi kết thúc 30 phút
 * Kết quả kỳ vọng:
 *   - Không bị rò rỉ RAM (Memory Leak) hoặc tích lũy file tạm không giải phóng
 *   - Không worker crash / restart giữa chừng
 *   - 100% kết quả phân tích có thể truy xuất thành công
 * Điều kiện tiên quyết:
 *   - Bật giám sát tài nguyên máy chủ (docker stats hoặc htop/Prometheus)
 *   - Có cơ chế dọn dẹp file test sau bài chạy
 * Chạy:
 *   k6 run 17-worker-soak.js
 * ============================================================
 */

import http from 'k6/http';
import { check, sleep } from 'k6';
import { Trend, Rate, Counter } from 'k6/metrics';

import { BASE_URL, AUTH_EMAIL, AUTH_PASSWORD } from '../../config/env.js';
import { getAuthToken } from '../../helpers/auth.js';
import { uploadCv, makeSyntheticPdfBytes } from '../../helpers/cv-upload.js';
import { triggerCvAnalysis, pollTaskResult, analysisTotalDuration } from '../../helpers/polling.js';
import { logTestSummary } from '../../helpers/reporter.js';

// Custom metrics theo dõi suy giảm hiệu năng theo thời gian
const soakIterationDuration = new Trend('cv_soak_iteration_duration', true);
const soakErrorRate          = new Rate('cv_soak_error_rate');
const completedTasksCounter  = new Counter('cv_soak_completed_tasks');

export const options = {
  scenarios: {
    worker_soak: {
      executor: 'constant-vus',
      vus: 5,
      duration: '30m',
    },
  },
  thresholds: {
    // Trong bài soak kéo dài 30m, nới lỏng nhẹ để phát hiện sustained degradation
    http_req_failed: ['rate<0.02'],
    analysis_total_duration: ['p(95)<30000'], // Giữ vững SLA < 30s
    cv_soak_error_rate: ['rate<0.02'],
    checks: ['rate>=0.98'],
  },
};

const SAMPLE_1MB = makeSyntheticPdfBytes(1024 * 1024, 'cv_soak_1mb');

export default function () {
  const token = getAuthToken(BASE_URL, AUTH_EMAIL, AUTH_PASSWORD);
  if (!token) {
    soakErrorRate.add(1);
    sleep(5);
    return;
  }

  const iterStart = Date.now();
  const filename = `soak_cv_vu${__VU}_it${__ITER}.pdf`;

  // 1. Upload CV 1MB
  const uploadRes = uploadCv(BASE_URL, token, SAMPLE_1MB, filename, 'application/pdf');
  if (!uploadRes.cvId) {
    soakErrorRate.add(1);
    sleep(5);
    return;
  }

  // 2. Trigger phân tích
  const trigger = triggerCvAnalysis(BASE_URL, token, uploadRes.cvId);
  if (!trigger.taskId) {
    soakErrorRate.add(1);
    sleep(5);
    return;
  }

  // 3. Poll kết quả
  const poll = pollTaskResult(BASE_URL, token, trigger.taskId, {
    maxWaitMs: 40000,
    intervalMs: 2000,
  });

  const pass = check(poll.response, {
    'task completed successfully': () => poll.finalStatus === 'completed',
    'result contains valid score': () => poll.result && typeof poll.result.score === 'number',
    'completed within 30s': () => poll.totalWaitMs <= 30000,
  });

  soakErrorRate.add(!pass);
  if (pass) completedTasksCounter.add(1);

  soakIterationDuration.add(Date.now() - iterStart);

  // Nghỉ 5s giữa các lần lặp để worker có thời gian giải phóng RAM / GC
  sleep(5);
}

export function handleSummary(data) {
  return logTestSummary(data, 'PERF-CV-007', 'Soak worker 30 phút (5 VU, theo dõi rò rỉ RAM và file tạm)');
}

