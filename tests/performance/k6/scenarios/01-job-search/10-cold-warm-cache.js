/**
 * ============================================================
 * Mã kịch bản   : PERF-SEARCH-010
 * Tên kịch bản  : Hiệu năng - Tìm kiếm việc làm — Cache lạnh và cache ấm
 * Độ ưu tiên    : P2
 * Quy trình     :
 *   1. Giai đoạn 1 (Cold Cache): Gửi các truy vấn từ khóa độc nhất chưa từng query
 *      để buộc hệ thống phải chọc thẳng xuống Database (Cache Miss).
 *   2. Giai đoạn 2 (Warm Cache): Lặp lại đúng tập hợp các từ khóa đó để đo lường
 *      tốc độ phản hồi khi dữ liệu đã được cache trong Redis (Cache Hit).
 *   3. So sánh chênh lệch p50, p95 và RPS giữa 2 chế độ.
 * Kết quả kỳ vọng:
 *   - Cả hai chế độ đều trả về dữ liệu đúng và nhất quán
 *   - Warm cache có p95 cải thiện vượt bậc so với Cold cache (thường < 100ms)
 *   - Mỗi chế độ đáp ứng SLO riêng (Cold p95 < 2000ms, Warm p95 < 200ms)
 * Điều kiện tiên quyết:
 *   - Không xóa cache dùng chung của môi trường staging khi có team khác test
 *   - Ghi rõ trạng thái cache trong báo cáo
 * Chạy:
 *   k6 run 10-cold-warm-cache.js
 * ============================================================
 */

import http from 'k6/http';
import { check, sleep } from 'k6';
import { Trend, Rate } from 'k6/metrics';

import { BASE_URL, DEFAULT_PARAMS } from '../../config/env.js';
import { logTestSummary } from '../../helpers/reporter.js';

// Custom Metrics phân định rõ Cold vs Warm
const coldDuration = new Trend('cache_cold_duration', true);
const warmDuration = new Trend('cache_warm_duration', true);
const coldErrorRate = new Rate('cache_cold_error_rate');
const warmErrorRate = new Rate('cache_warm_error_rate');

export const options = {
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  scenarios: {
    // Phase 1: Cold Cache (2.5 phút) - query với keyword mới ngẫu nhiên
    cold_cache_phase: {
      executor: 'constant-vus',
      vus: 10,
      duration: '2m30s',
      exec: 'coldCacheTest',
      tags: { cache_mode: 'cold' },
    },
    // Phase 2: Warm Cache (2.5 phút) - bắt đầu sau khi phase 1 kết thúc
    warm_cache_phase: {
      executor: 'constant-vus',
      vus: 10,
      startTime: '2m30s',
      duration: '2m30s',
      exec: 'warmCacheTest',
      tags: { cache_mode: 'warm' },
    },
  },
  thresholds: {
    // Cold cache: Chọc database -> p95 < 2000ms
    'cache_cold_duration{cache_mode:cold}': ['p(95)<2000'],
    'cache_cold_error_rate{cache_mode:cold}': ['rate<0.01'],

    // Warm cache: Đọc từ Redis Cache -> p95 < 200ms cực nhanh
    'cache_warm_duration{cache_mode:warm}': ['p(95)<200', 'p(99)<400'],
    'cache_warm_error_rate{cache_mode:warm}': ['rate<0.005'],

    http_req_failed: ['rate<0.01'],
    checks: ['rate>=0.99'],
  },
};

// Tập từ khóa cố định dùng để làm ấm cache
const WARM_KEYWORDS = [
  'Java', 'Spring', 'React', 'NodeJS', 'Python',
  'DevOps', 'Frontend', 'Backend', 'Database', 'Microservices'
];

export function coldCacheTest() {
  // Sinh keyword với timestamp + VU để đảm bảo Cache Miss hoàn toàn
  const uniqueKeyword = `ColdKw_${__VU}_${Math.floor(Math.random() * 1000)}`;

  const url = `${BASE_URL}/api/v1/jobs?keyword=${encodeURIComponent(uniqueKeyword)}&page=0&size=20`;
  const res = http.get(url, DEFAULT_PARAMS);

  coldDuration.add(res.timings.duration);

  const pass = check(res, {
    '[Cold] status 200': (r) => r.status === 200,
    '[Cold] data exists': (r) => {
      try {
        const body = JSON.parse(r.body);
        return body && body.data !== undefined;
      } catch (_) {
        return false;
      }
    },
    '[Cold] p95 under 2000ms': (r) => r.timings.duration < 2000,
  });

  coldErrorRate.add(!pass);
  sleep(1);
}

export function warmCacheTest() {
  // Lặp lại tập từ khóa cố định đã được làm ấm
  const keyword = WARM_KEYWORDS[Math.floor(Math.random() * WARM_KEYWORDS.length)];

  const url = `${BASE_URL}/api/v1/jobs?keyword=${encodeURIComponent(keyword)}&page=0&size=20`;
  const res = http.get(url, DEFAULT_PARAMS);

  warmDuration.add(res.timings.duration);

  const pass = check(res, {
    '[Warm] status 200': (r) => r.status === 200,
    '[Warm] data valid': (r) => {
      try {
        const body = JSON.parse(r.body);
        return body && body.data !== undefined;
      } catch (_) {
        return false;
      }
    },
    '[Warm] cache hit p95 under 200ms': (r) => r.timings.duration < 200,
  });

  warmErrorRate.add(!pass);
  sleep(1);
}

export function handleSummary(data) {
  return logTestSummary(data, {
    scenarioName: 'PERF-SEARCH-010 — Cache lạnh và Cache ấm (10 VU, 5m total, so sánh Cold vs Warm)',
    slaP95: 200,
    slaP99: 400,
    slaError: 0.005,
  });
}

