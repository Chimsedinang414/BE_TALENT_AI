/**
 * ============================================================
 * Mã kịch bản   : PERF-SEARCH-007
 * Tên kịch bản  : Hiệu năng - Tìm kiếm việc làm — Query nhiều kết quả
 * Độ ưu tiên    : P1
 * Quy trình     :
 *   1. Dùng các từ khóa phổ biến khớp ít nhất 5.000 / 10.000 tin tuyển dụng (Java, Backend, Developer...)
 *   2. Chạy 30 VU trong 5 phút với page size hợp lệ (size=20)
 *   3. Assert: Phân trang đúng, không trả toàn bộ dataset một lần, p95 < 2000ms, lỗi < 1%
 * Kết quả kỳ vọng:
 *   - Phản hồi phân trang đúng (size <= 20, totalElements >= 1000)
 *   - p95 < 2000ms, error rate < 1% (ngưỡng đề xuất cần duyệt)
 *   - Không trả toàn bộ dataset làm nghẽn mạng/bộ nhớ
 * Điều kiện tiên quyết:
 *   - Dataset staging đã seed 10.000 tin tuyển dụng
 *   - Có database index theo thiết kế trên title/description
 * Chạy:
 *   k6 run 07-query-many-results.js
 *   k6 run --env BASE_URL=http://<IP-EC2>:3000 07-query-many-results.js
 * ============================================================
 */

import http from 'k6/http';
import { check, sleep } from 'k6';
import { Trend, Rate } from 'k6/metrics';

import { BASE_URL, DEFAULT_PARAMS } from '../../config/env.js';
import { logTestSummary } from '../../helpers/reporter.js';
import keywords from '../../data/keywords.js';

// Custom Metrics
const searchManyDuration = new Trend('search_many_results_duration', true);
const errorRate = new Rate('search_many_results_error_rate');

export const options = {
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  scenarios: {
    many_results: {
      executor: 'constant-vus',
      vus: 30,
      duration: '5m',
    },
  },
  thresholds: {
    // SLO đề xuất: p95 < 2000ms, lỗi < 1%
    http_req_duration: ['p(95)<2000', 'p(99)<4000'],
    http_req_failed: ['rate<0.01'],
    search_many_results_duration: ['p(95)<2000'],
    search_many_results_error_rate: ['rate<0.01'],
    checks: ['rate>=0.99'],
  },
};

export default function () {
  // Lấy từ khóa phổ biến có độ phủ cao
  const highKwList = keywords.highResults;
  const keyword = highKwList[Math.floor(Math.random() * highKwList.length)];

  const url = `${BASE_URL}/api/v1/jobs?keyword=${encodeURIComponent(keyword)}&page=0&size=20`;
  const res = http.get(url, DEFAULT_PARAMS);

  const start = Date.now();
  searchManyDuration.add(res.timings.duration);

  const pass = check(res, {
    'status is 200': (r) => r.status === 200,
    'has data payload': (r) => {
      try {
        const body = JSON.parse(r.body);
        return body && body.data !== undefined;
      } catch (_) {
        return false;
      }
    },
    'content is array and respects pageSize <= 20': (r) => {
      try {
        const body = JSON.parse(r.body);
        const list = body.data?.items || body.data?.content || body.data?.jobs || (Array.isArray(body.data) ? body.data : []);
        return Array.isArray(list) && list.length <= 20 && list.length > 0;
      } catch (_) {
        return false;
      }
    },
    'response under 2000ms': (r) => r.timings.duration < 2000,
  });

  errorRate.add(!pass);

  // Think time 1s theo đặc tả
  sleep(1);
}

export function handleSummary(data) {
  return logTestSummary(data, {
    scenarioName: 'PERF-SEARCH-007 — Query nhiều kết quả (30 VU, 5m, size=20)',
    slaP95: 2000,
    slaP99: 4000,
    slaError: 0.01,
  });
}

