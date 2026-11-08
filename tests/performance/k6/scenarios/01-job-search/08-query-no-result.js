/**
 * ============================================================
 * Mã kịch bản   : PERF-SEARCH-008
 * Tên kịch bản  : Hiệu năng - Tìm kiếm việc làm — Query không có kết quả
 * Độ ưu tiên    : P2
 * Quy trình     :
 *   1. Chạy 30 VU trong 5 phút với từ khóa không khớp: "zzNoJob987"
 *   2. Assert: status 200, danh sách kết quả rỗng ([]), total = 0
 *   3. Không coi empty result là lỗi hệ thống
 * Kết quả kỳ vọng:
 *   - Phản hồi 200 với payload rỗng hợp lệ
 *   - p95 < 2000ms, error rate < 1% (ngưỡng đề xuất cần duyệt)
 * Điều kiện tiên quyết:
 *   - Dùng từ khóa "zzNoJob987"
 *   - Xác nhận trong 10.000 tin tuyển dụng không có fixture nào khớp từ khóa này
 * Chạy:
 *   k6 run 08-query-no-result.js
 * ============================================================
 */

import http from 'k6/http';
import { check, sleep } from 'k6';
import { Trend, Rate } from 'k6/metrics';

import { BASE_URL, DEFAULT_PARAMS } from '../../config/env.js';
import { logTestSummary } from '../../helpers/reporter.js';

// Custom Metrics
const emptySearchDuration = new Trend('search_no_result_duration', true);
const errorRate = new Rate('search_no_result_error_rate');

export const options = {
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  scenarios: {
    no_results: {
      executor: 'constant-vus',
      vus: 30,
      duration: '5m',
    },
  },
  thresholds: {
    // SLO đề xuất: p95 < 2000ms, lỗi < 1%
    http_req_duration: ['p(95)<2000', 'p(99)<4000'],
    http_req_failed: ['rate<0.01'],
    search_no_result_duration: ['p(95)<2000'],
    search_no_result_error_rate: ['rate<0.01'],
    checks: ['rate>=0.99'],
  },
};

export default function () {
  // Từ khóa được chỉ định rõ trong đặc tả dự án
  const noMatchKeyword = 'zzNoJob987';

  const url = `${BASE_URL}/api/v1/jobs?keyword=${encodeURIComponent(noMatchKeyword)}&page=0&size=20`;
  const res = http.get(url, DEFAULT_PARAMS);

  emptySearchDuration.add(res.timings.duration);

  const pass = check(res, {
    'status is 200 OK': (r) => r.status === 200,
    'has valid response structure': (r) => {
      try {
        const body = JSON.parse(r.body);
        return body && body.data !== undefined;
      } catch (_) {
        return false;
      }
    },
    'content is empty array (0 results)': (r) => {
      try {
        const body = JSON.parse(r.body);
        const list = body.data?.items || body.data?.content || body.data?.jobs || (Array.isArray(body.data) ? body.data : []);
        return Array.isArray(list) && list.length === 0;
      } catch (_) {
        return false;
      }
    },
    'totalElements is 0': (r) => {
      try {
        const body = JSON.parse(r.body);
        const total = body.data?.totalElements !== undefined ? body.data.totalElements : body.data?.total;
        return total === 0 || total === undefined; // Nếu API bọc pagination
      } catch (_) {
        return false;
      }
    },
    'response under 2000ms': (r) => r.timings.duration < 2000,
  });

  errorRate.add(!pass);

  // Think time 1s
  sleep(1);
}

export function handleSummary(data) {
  return logTestSummary(data, {
    scenarioName: 'PERF-SEARCH-008 — Query không có kết quả (30 VU, 5m, keyword=zzNoJob987)',
    slaP95: 2000,
    slaP99: 4000,
    slaError: 0.01,
  });
}

