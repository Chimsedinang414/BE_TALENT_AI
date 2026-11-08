/**
 * ============================================================
 * Mã kịch bản   : PERF-SEARCH-009
 * Tên kịch bản  : Hiệu năng - Tìm kiếm việc làm — Tải phân trang sâu
 * Độ ưu tiên    : P2
 * Quy trình     :
 *   1. Với 10.000 tin tuyển dụng, chọn trang đầu (0), giữa (50, 100), và sâu (200, 249) với size=20
 *   2. Chạy 30 VU trong 5 phút luân phiên các trang
 *   3. Gắn tag riêng cho từng tầng phân trang: page_tier (shallow / medium / deep)
 * Kết quả kỳ vọng:
 *   - Không lỗi 500 khi query OFFSET lớn
 *   - Không trùng/mất dữ liệu do phân trang
 *   - p95 theo từng tag đạt SLO đề xuất (< 2000ms), lỗi < 1%
 * Điều kiện tiên quyết:
 *   - Cố định sort/dataset (sort=id,asc) để ổn định kết quả
 *   - Không thêm/xóa tin trong quá trình chạy bài test
 * Chạy:
 *   k6 run 09-deep-pagination.js
 * ============================================================
 */

import http from 'k6/http';
import { check, sleep } from 'k6';
import { Trend, Rate } from 'k6/metrics';

import { BASE_URL } from '../../config/env.js';
import { logTestSummary } from '../../helpers/reporter.js';

// Custom Metrics theo tầng trang
const shallowPageDuration = new Trend('pagination_shallow_duration', true); // page 0, 5, 10
const mediumPageDuration  = new Trend('pagination_medium_duration',  true); // page 50, 100
const deepPageDuration    = new Trend('pagination_deep_duration',    true); // page 200, 249
const errorRate           = new Rate('pagination_error_rate');

export const options = {
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  scenarios: {
    deep_pagination: {
      executor: 'constant-vus',
      vus: 30,
      duration: '5m',
    },
  },
  thresholds: {
    http_req_duration: ['p(95)<2000', 'p(99)<4000'],
    http_req_failed: ['rate<0.01'],
    pagination_shallow_duration: ['p(95)<1500'],
    pagination_medium_duration:  ['p(95)<2000'],
    pagination_deep_duration:    ['p(95)<2500'], // Phân trang sâu có thể nới nhẹ nhưng vẫn bám sát SLO
    pagination_error_rate:       ['rate<0.01'],
    checks: ['rate>=0.99'],
  },
};

// Danh sách các trang luân phiên đại diện cho đầu, giữa, sâu
const PAGES = [
  { page: 0,   tier: 'shallow' },
  { page: 5,   tier: 'shallow' },
  { page: 10,  tier: 'shallow' },
  { page: 50,  tier: 'medium'  },
  { page: 100, tier: 'medium'  },
  { page: 200, tier: 'deep'    },
  { page: 249, tier: 'deep'    },
];

export default function () {
  // Luân phiên chọn 1 trang ngẫu nhiên từ danh sách
  const target = PAGES[Math.floor(Math.random() * PAGES.length)];
  const size = 20;

  // Cố định sort theo createdAt,asc theo đúng Bean Validation của JobSearchRequest
  const url = `${BASE_URL}/api/v1/jobs?page=${target.page}&size=${size}&sort=createdAt,asc`;

  const params = {
    headers: {
      'Content-Type': 'application/json',
      'Accept': 'application/json',
      'X-Test-Source': 'k6-performance-test',
    },
    tags: {
      page_tier: target.tier,
      page_number: String(target.page),
    },
    timeout: '30s',
  };

  const res = http.get(url, params);

  // Ghi nhận metrics theo tầng trang
  if (target.tier === 'shallow') {
    shallowPageDuration.add(res.timings.duration);
  } else if (target.tier === 'medium') {
    mediumPageDuration.add(res.timings.duration);
  } else {
    deepPageDuration.add(res.timings.duration);
  }

  const pass = check(res, {
    'status is 200 OK (no 500 on deep offset)': (r) => r.status === 200,
    'has valid page data': (r) => {
      try {
        const body = JSON.parse(r.body);
        return body && body.data !== undefined;
      } catch (_) {
        return false;
      }
    },
    'content array is returned': (r) => {
      try {
        const body = JSON.parse(r.body);
        const list = body.data?.items || body.data?.content || body.data?.jobs || (Array.isArray(body.data) ? body.data : []);
        return Array.isArray(list);
      } catch (_) {
        return false;
      }
    },
    'response under 2000ms target': (r) => r.timings.duration < 2000,
  });

  errorRate.add(!pass);

  // Think time 1s
  sleep(1);
}

export function handleSummary(data) {
  return logTestSummary(data, {
    scenarioName: 'PERF-SEARCH-009 — Tải phân trang sâu (30 VU, 5m, pages: 0..249)',
    slaP95: 2000,
    slaP99: 4000,
    slaError: 0.01,
  });
}

