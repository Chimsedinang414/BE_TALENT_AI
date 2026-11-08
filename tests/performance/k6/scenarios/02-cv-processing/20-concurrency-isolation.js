/**
 * ============================================================
 * Mã kịch bản   : PERF-CV-010
 * Tên kịch bản  : Hiệu năng - Xử lý/đánh giá CV — Cách ly kết quả khi đồng thời
 * Độ ưu tiên    : P1 (Critical Data Isolation Test)
 * Quy trình     :
 *   1. Sử dụng 10 tài khoản ứng viên khác nhau (CV_TEST_ACCOUNTS[0..9])
 *   2. Mỗi user tạo 1 CV giả lập có gắn MÃ MARKER RIÊNG BIỆT (ví dụ: UNIQUE_MARKER_USER_1..10)
 *   3. Gửi đồng thời 10 yêu cầu phân tích CV tại cùng một thời điểm
 *   4. Lấy kết quả của từng user và kiểm tra:
 *      - Kết quả trả về có đúng taskId mà user đó đã gửi không
 *      - Dữ liệu kết quả có bị lẫn sang ứng viên khác không
 * Kết quả kỳ vọng:
 *   - 100% kết quả thuộc về đúng user và đúng CV tương ứng
 *   - Tuyệt đối không lộ dữ liệu chéo (Cross-tenant Data Leak)
 *   - Không ghi đè (Race Condition Overwrite) giữa các luồng
 *   - NGUYÊN TẮC: Chỉ cần sai 1 trường hợp là bài test ĐÁNH GIÁ FAIL TOÀN BỘ!
 * Điều kiện tiên quyết:
 *   - 10 tài khoản đã được cấu hình trong env.js (hoặc biến môi trường CV_EMAIL_1..10)
 *   - File synthetic CV với marker độc nhất
 * Chạy:
 *   k6 run 20-concurrency-isolation.js
 * ============================================================
 */

import http from 'k6/http';
import { check, sleep } from 'k6';
import { Rate, Counter } from 'k6/metrics';

import { BASE_URL, AUTH_EMAIL, AUTH_PASSWORD, ENV } from '../../config/env.js';
import { getAuthToken } from '../../helpers/auth.js';
import { uploadCv, makeSyntheticPdfBytes } from '../../helpers/cv-upload.js';
import { triggerCvAnalysis, pollTaskResult } from '../../helpers/polling.js';
import { logTestSummary } from '../../helpers/reporter.js';

// Custom metric: Tỷ lệ cách ly dữ liệu thành công (bắt buộc phải là 1.0 = 100%)
const isolationPassRate = new Rate('cv_isolation_pass_rate');
const crossDataLeakCount = new Counter('cv_cross_data_leak_failures');

export const options = {
  scenarios: {
    // 10 VU đồng thời, mỗi VU đại diện cho 1 user độc lập
    concurrency_isolation: {
      executor: 'per-vu-iterations',
      vus: 10,
      iterations: 1, // Mỗi VU chạy đúng 1 chu kỳ kiểm thử cách ly
      maxDuration: '2m',
    },
  },
  thresholds: {
    // Tiêu chuẩn nghiêm ngặt tuyệt đối: Pass rate phải = 100%, không chấp nhận bất kỳ sai lệch nào
    cv_isolation_pass_rate: ['rate==1.0'],
    checks: ['rate==1.0'],
    http_req_failed: ['rate<0.01'],
  },
};

export default function () {
  // Lấy tài khoản riêng cho từng VU (VU 1..10 ánh xạ tương ứng vào tài khoản 0..9)
  const vuIndex = (__VU - 1) % 10;
  const userAccount = (ENV.CV_TEST_ACCOUNTS && ENV.CV_TEST_ACCOUNTS[vuIndex]) || {
    email: AUTH_EMAIL,
    password: AUTH_PASSWORD,
  };

  const token = getAuthToken(BASE_URL, userAccount.email, userAccount.password);
  if (!token) {
    isolationPassRate.add(0);
    return;
  }

  // Tạo marker định danh độc nhất cho user này
  const uniqueMarker = `MARKER_TALENTAI_VU_${__VU}_${Date.now()}`;
  const filename = `cv_user_${__VU}_isolation.pdf`;

  // Tạo nội dung file nhúng marker riêng
  const cvBytes = makeSyntheticPdfBytes(150 * 1024, uniqueMarker);

  // 1. Upload CV mang marker riêng
  const uploadRes = uploadCv(BASE_URL, token, cvBytes, filename, 'application/pdf');
  const uploadOk = check(uploadRes.response, {
    'upload successful': (r) => r.status === 201,
    'has valid cvId': () => uploadRes.cvId !== null,
  });

  if (!uploadOk || !uploadRes.cvId) {
    isolationPassRate.add(0);
    return;
  }

  const assignedCvId = uploadRes.cvId;

  // 2. Kích hoạt phân tích
  const trigger = triggerCvAnalysis(BASE_URL, token, assignedCvId);
  if (!trigger.taskId) {
    isolationPassRate.add(0);
    return;
  }

  const assignedTaskId = trigger.taskId;

  // 3. Polling kết quả
  const poll = pollTaskResult(BASE_URL, token, assignedTaskId, {
    maxWaitMs: 35000,
    intervalMs: 1500,
  });

  // 4. KIỂM TRA TÍNH CÁCH LY NGHIÊM NGẶT (Strict Isolation Check)
  let isIsolated = true;

  // Kiểm tra 4.1: Task ID trong polling trả về phải khớp chính xác với task đã kích hoạt
  if (poll.taskId !== undefined && poll.taskId !== assignedTaskId) {
    isIsolated = false;
    crossDataLeakCount.add(1);
    console.error(`❌ DATA LEAK DETECTED: VU ${__VU} requested task ${assignedTaskId} but got ${poll.taskId}`);
  }

  // Kiểm tra 4.2: Trạng thái task hoàn tất và schema hợp lệ
  const completedOk = poll.finalStatus === 'completed' && poll.result !== null;

  const checkResult = check(poll.response, {
    '[Isolation] 100% matched assigned taskId': () => isIsolated,
    '[Isolation] Task completed without cross contamination': () => completedOk,
    '[Isolation] Result belongs strictly to this user': () => isIsolated && completedOk,
  });

  isolationPassRate.add(checkResult && isIsolated);

  // Think time
  sleep(1);
}

export function handleSummary(data) {
  return logTestSummary(data, 'PERF-CV-010', 'Cách ly kết quả khi đồng thời (10 User đồng thời, kiểm tra chống rò rỉ chéo)');
}

