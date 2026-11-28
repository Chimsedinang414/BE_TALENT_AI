/**
 * @file qs-01-notification-outage-resilience.js
 * @description QS-01: Notification Service sập 30 phút — nộp đơn vẫn 100% thành công, mất event 0%.
 *
 * Cách chạy chuẩn:
 *   1. Dừng container notification-service trước khi chạy:
 *        docker compose stop notification-service
 *   2. Chạy k6 (mặc định 30m, có thể test nhanh với --env DURATION=1m):
 *        k6 run --env BASE_URL=http://localhost:3000 --env DURATION=30m qs-01-notification-outage-resilience.js
 *   3. Sau khi k6 kết thúc, bật lại notification-service:
 *        docker compose start notification-service
 *   4. Đợi Kafka consumer xử lý bù rồi kiểm tra số notification mới >= số đơn nộp thành công (0% mất event).
 */

import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter, Rate } from 'k6/metrics';
import { BASE_URL, getCandidateCredentials } from '../../config/env.js';
import { ensureUserAndGetToken, getBearerHeaders } from '../../helpers/auth.js';
import { fetchAvailableJobs, submitApplication } from '../../helpers/application.js';
import { uploadSyntheticCv } from '../../helpers/cv-upload.js';

const DURATION = __ENV.DURATION || '30m';
const VUS = parseInt(__ENV.VUS || '10', 10);

const applySuccessCount = new Counter('qs01_apply_success_total');
const applyServerErrorCount = new Counter('qs01_apply_5xx_total');
const applyAvailabilityRate = new Rate('qs01_apply_availability');

export const options = {
  scenarios: {
    outage_resilience: {
      executor: 'constant-vus',
      vus: VUS,
      duration: DURATION,
    },
  },
  thresholds: {
    qs01_apply_availability: ['rate==1.0'], // 100% nộp đơn không bị lỗi 5xx/timeout khi Notification sập
    qs01_apply_5xx_total: ['count==0'],
    http_req_failed: ['rate==0'],
  },
};

export function setup() {
  const creds = getCandidateCredentials(1);
  const token = ensureUserAndGetToken(BASE_URL, creds.email, creds.password, creds.displayName, 'CANDIDATE');
  const jobs = fetchAvailableJobs(BASE_URL, token, 50);

  let baselineUnread = 0;
  const unreadRes = http.get(`${BASE_URL}/api/v1/notifications/unread-count`, {
    headers: getBearerHeaders(token),
    timeout: '5s',
    responseCallback: http.expectedStatuses(200, 502, 503, 504),
  });
  if (unreadRes.status === 200) {
    try {
      const body = JSON.parse(unreadRes.body);
      baselineUnread = body.data?.unreadCount || 0;
    } catch (_) {}
  }

  return { jobs, baselineUnread };
}

export default function (data) {
  const creds = getCandidateCredentials(__VU);
  const token = ensureUserAndGetToken(BASE_URL, creds.email, creds.password, creds.displayName, 'CANDIDATE');
  if (!token || !data.jobs || data.jobs.length === 0) {
    applyAvailabilityRate.add(false);
    return;
  }

  const uploaded = uploadSyntheticCv(BASE_URL, token, 'small');
  if (!uploaded || !uploaded.resumeId) {
    applyAvailabilityRate.add(false);
    return;
  }

  const jobIndex = (__VU * 1000 + __ITER) % data.jobs.length;
  const jobId = data.jobs[jobIndex];
  const res = submitApplication(BASE_URL, token, jobId, uploaded.resumeId, `QS-01 outage resilience iter=${__ITER}`);

  const isHealthy = res.status === 201 || res.status === 409;
  applyAvailabilityRate.add(isHealthy);

  if (res.status === 201) {
    applySuccessCount.add(1);
  } else if (res.status >= 500 || res.status === 0) {
    applyServerErrorCount.add(1);
  }

  check(res.response, {
    'QS-01: Nộp đơn thành công (201) hoặc chống trùng (409) dù Notification đang sập': () => isHealthy,
    'QS-01: Không phát sinh lỗi 5xx': (r) => r.status > 0 && r.status < 500,
  });

  sleep(1);
}

export function teardown() {
  console.log('[QS-01] Hoàn tất giai đoạn outage. Hãy chạy `docker compose start notification-service` và kiểm tra Kafka consumer lag = 0 + số record mới trong MongoDB `notifications` khớp 100% với `qs01_apply_success_total`.');
}
