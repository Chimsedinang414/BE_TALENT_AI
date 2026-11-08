/**
 * @file thresholds.js
 * @description Centralized k6 threshold definitions for TalentAI performance tests.
 *
 * SLA Targets (from project requirements):
 *   - p95 response time  < 200ms
 *   - p99 response time  < 400ms
 *   - Error rate         < 0.5% (0.005)
 *   - Min request rate   > 1 req/s
 *
 * Three threshold profiles are exported:
 *   - standardThresholds : Default strict SLA (smoke, baseline, target-load)
 *   - soakThresholds     : Relaxed for long-running soak tests (memory leak detection)
 *   - stressThresholds   : Very relaxed for stress/breakpoint tests (find limits)
 */

// ---------------------------------------------------------------------------
// Standard (strict) thresholds — applies to smoke, baseline, target-load tests
// ---------------------------------------------------------------------------
export const standardThresholds = {
  // 95th percentile must stay under 200 ms (SLA requirement)
  http_req_duration: ['p(95)<200', 'p(99)<400'],

  // Less than 0.5% of requests may fail (non-2xx / network error)
  http_req_failed: ['rate<0.005'],

  // Sanity check: at least 1 request per second must be processed
  http_reqs: ['rate>1'],

  // Individual check pass rate must be >= 99%
  checks: ['rate>=0.99'],
};

// ---------------------------------------------------------------------------
// TalentAI Official Benchmark Thresholds (Theo bảng phân công kiểm thử hiệu năng)
// Lưu ý: Ngưỡng đề xuất từ bảng kiểm thử dự án TalentAI (cần duyệt chính thức)
// ---------------------------------------------------------------------------
export const searchThresholds = {
  // Steady state: p95 < 2000ms theo đúng đặc tả PERF-SEARCH-001 -> PERF-SEARCH-010
  http_req_duration: ['p(95)<2000', 'p(99)<4000'],
  http_req_failed: ['rate<0.01'],
  http_reqs: ['rate>1'],
  checks: ['rate>=0.99'],
};

export const cvSubmitThresholds = {
  // Submit p95 < 2000ms
  http_req_duration: ['p(95)<2000', 'p(99)<4000'],
  http_req_failed: ['rate<0.01'],
  checks: ['rate>=0.99'],
};

export const cvCompleteThresholds = {
  // Hoàn tất p95 < 30s (30000ms)
  analysis_total_duration: ['p(95)<30000', 'p(99)<45000'],
  http_req_failed: ['rate<0.01'],
};

// ---------------------------------------------------------------------------
// Soak thresholds — slightly relaxed for 30-minute endurance runs.
// Rationale: minor GC pauses or connection-pool resizing can cause short
// spikes; we care about sustained degradation, not momentary blips.
// ---------------------------------------------------------------------------
export const soakThresholds = {
  // Allow up to 300 ms p95 during long soak (account for minor GC pauses)
  http_req_duration: ['p(95)<300', 'p(99)<600'],

  // Allow up to 1% error rate during soak (reconnect events, etc.)
  http_req_failed: ['rate<0.01'],

  // Still need healthy throughput
  http_reqs: ['rate>1'],

  // Check pass rate can be slightly lower during long runs
  checks: ['rate>=0.98'],
};

// ---------------------------------------------------------------------------
// Stress / Breakpoint thresholds — very relaxed, goal is to find the
// breaking point, NOT to enforce SLA. Thresholds here just prevent k6
// from aborting before we reach the target VU level.
// ---------------------------------------------------------------------------
export const stressThresholds = {
  // 1 second p95 is acceptable during stress — we are looking for breakpoints
  http_req_duration: ['p(95)<1000', 'p(99)<2000'],

  // Up to 10% error rate before we consider the system "broken"
  http_req_failed: ['rate<0.10'],

  // No strict throughput requirement during stress
  http_reqs: ['rate>0'],

  // Checks can degrade significantly under stress
  checks: ['rate>=0.80'],
};

// ---------------------------------------------------------------------------
// Spike thresholds — stricter on recovery, relaxed on the spike peak itself
// ---------------------------------------------------------------------------
export const spikeThresholds = {
  http_req_duration: ['p(95)<500', 'p(99)<1000'],
  http_req_failed: ['rate<0.02'],
  http_reqs: ['rate>1'],
  checks: ['rate>=0.95'],
};

// ---------------------------------------------------------------------------
// Cache-comparison thresholds — special metrics for cold vs warm cache tests
// ---------------------------------------------------------------------------
export const cacheThresholds = {
  http_req_duration: ['p(95)<200', 'p(99)<400'],
  http_req_failed: ['rate<0.005'],
  http_reqs: ['rate>1'],
  checks: ['rate>=0.99'],
  // Custom trend metrics defined per-scenario
  'cold_cache_duration{scenario:cold}': ['p(95)<500'],
  'warm_cache_duration{scenario:warm}': ['p(95)<50'],
};

// Default export is the standard (strict) thresholds
export default standardThresholds;
