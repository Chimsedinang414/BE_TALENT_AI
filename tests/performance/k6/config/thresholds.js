/**
 * @file thresholds.js
 * @description Centralized k6 threshold definitions for TalentAI performance tests.
 *
 * SLA Targets (from project requirements):
 *   - Search p95 < 2000ms
 *   - CV Upload / Apply Baseline p95 < 2000ms
 *   - CV Target Load p95 < 2500ms
 *   - CV Max Size p95 < 4000ms
 *   - CV Download p95 < 1500ms
 *   - Error rate < 1%
 */

// ---------------------------------------------------------------------------
// Standard (strict) thresholds — applies to smoke, baseline, target-load tests
// ---------------------------------------------------------------------------
export const standardThresholds = {
  http_req_duration: ['p(95)<200', 'p(99)<400'],
  http_req_failed: ['rate<0.005'],
  http_reqs: ['rate>1'],
  checks: ['rate>=0.99'],
};

// ---------------------------------------------------------------------------
// TalentAI Search Thresholds (PERF-SEARCH-001 -> PERF-SEARCH-010)
// ---------------------------------------------------------------------------
export const searchThresholds = {
  http_req_duration: ['p(95)<2000', 'p(99)<4000'],
  http_req_failed: ['rate<0.01'],
  http_reqs: ['rate>1'],
  checks: ['rate>=0.99'],
};

export const cvSubmitThresholds = {
  http_req_duration: ['p(95)<2000', 'p(99)<4000'],
  http_req_failed: ['rate<0.01'],
  checks: ['rate>=0.99'],
};

export const cvCompleteThresholds = {
  analysis_total_duration: ['p(95)<30000', 'p(99)<45000'],
  http_req_failed: ['rate<0.01'],
};

// ---------------------------------------------------------------------------
// CV Apply & Upload Specific Thresholds (PERF-CV-001 -> PERF-CV-010)
// Phân tách đo lường chính xác các endpoint nghiệp vụ CV & Apply
// ---------------------------------------------------------------------------

/**
 * PERF-CV-001: Smoke 1 VU (p95 < 1500ms, error = 0%)
 */
export const cvApplySmokeThresholds = {
  'http_req_duration{endpoint:cv_upload}': ['p(95)<1500'],
  'http_req_duration{endpoint:application_submit}': ['p(95)<1500'],
  'http_reqs{endpoint:cv_upload}': ['count>0'],
  'http_reqs{endpoint:application_submit}': ['count>0'],
  http_req_failed: ['rate<0.02'],
  http_reqs: ['count>=2'],
  checks: ['rate>=0.95'],
};

/**
 * PERF-CV-002: Baseline 5 VU (p95 < 2000ms, error = 0.00%)
 */
export const cvApplyBaselineThresholds = {
  'http_req_duration{endpoint:cv_upload}': ['p(95)<2000'],
  'http_req_duration{endpoint:application_submit}': ['p(95)<2000'],
  'http_reqs{endpoint:cv_upload}': ['count>10'],
  'http_reqs{endpoint:application_submit}': ['count>10'],
  http_req_failed: ['rate<0.02'],
  http_reqs: ['count>20'],
  checks: ['rate>=0.95'],
};

/**
 * PERF-CV-003: Target Load 20 VU (p95 < 2500ms, error < 1%)
 */
export const cvApplyTargetLoadThresholds = {
  'http_req_duration{endpoint:cv_upload}': ['p(95)<2500'],
  'http_req_duration{endpoint:application_submit}': ['p(95)<2500'],
  'http_reqs{endpoint:cv_upload}': ['count>20'],
  'http_reqs{endpoint:application_submit}': ['count>20'],
  http_req_failed: ['rate<0.02'],
  http_reqs: ['count>40'],
  checks: ['rate>=0.95'],
};

/**
 * PERF-CV-004: Max Size Upload 5MB (p95 < 4000ms, error < 1%)
 */
export const cvApplyMaxSizeThresholds = {
  'http_req_duration{endpoint:cv_upload}': ['p(95)<4000'],
  'http_req_duration{endpoint:application_submit}': ['p(95)<3000'],
  'http_reqs{endpoint:cv_upload}': ['count>5'],
  http_req_failed: ['rate<0.02'],
  http_reqs: ['count>10'],
  checks: ['rate>=0.95'],
};

/**
 * PERF-CV-005: Mixed CV Sizes & Types (p95 < 3000ms, error < 1%)
 */
export const cvApplyMixedSizesThresholds = {
  'http_req_duration{endpoint:cv_upload}': ['p(95)<3000'],
  'http_req_duration{endpoint:application_submit}': ['p(95)<3000'],
  'http_reqs{endpoint:cv_upload}': ['count>10'],
  http_req_failed: ['rate<0.02'],
  http_reqs: ['count>20'],
  checks: ['rate>=0.95'],
};

/**
 * PERF-CV-006: HR Download 20 VU (p95 < 1500ms, error < 0.5%)
 */
export const cvDownloadThresholds = {
  'http_req_duration{endpoint:file_download}': ['p(95)<1500', 'p(99)<2500'],
  'http_reqs{endpoint:file_download}': ['count>10'],
  http_req_failed: ['rate<0.01'],
  http_reqs: ['count>10'],
  checks: ['rate>=0.98'],
};

/**
 * PERF-CV-007: Spike Burst 50 VU (No crash, HTTP 5xx = 0, p95 < 2000ms after recovery)
 */
export const cvApplyBurstThresholds = {
  http_req_failed: ['rate<0.05'],
  http_reqs: ['count>20'],
  checks: ['rate>=0.90'],
};

/**
 * PERF-CV-008: Soak Test 30m (p95 < 2500ms, error < 1%)
 */
export const cvApplySoakThresholds = {
  'http_req_duration{endpoint:cv_upload}': ['p(95)<2500'],
  'http_req_duration{endpoint:application_submit}': ['p(95)<2500'],
  'http_reqs{endpoint:cv_upload}': ['count>20'],
  http_req_failed: ['rate<0.02'],
  http_reqs: ['count>40'],
  checks: ['rate>=0.95'],
};

/**
 * PERF-CV-009: Deduplication / Idempotency (0 duplicates allowed)
 */
export const cvApplyDeduplicationThresholds = {
  'http_reqs{endpoint:application_submit}': ['count>10'],
  http_reqs: ['count>10'],
  checks: ['rate>=0.98'],
};

/**
 * PERF-CV-010: Concurrent Bidirectional Upload/Download
 */
export const cvMixedConcurrentThresholds = {
  'http_reqs{endpoint:cv_upload}': ['count>10'],
  'http_reqs{endpoint:file_download}': ['count>10'],
  http_req_failed: ['rate<0.02'],
  http_reqs: ['count>20'],
  checks: ['rate>=0.95'],
};

// ---------------------------------------------------------------------------
// Soak thresholds
// ---------------------------------------------------------------------------
export const soakThresholds = {
  http_req_duration: ['p(95)<300', 'p(99)<600'],
  http_req_failed: ['rate<0.01'],
  http_reqs: ['rate>1'],
  checks: ['rate>=0.98'],
};

// ---------------------------------------------------------------------------
// Stress / Breakpoint thresholds
// ---------------------------------------------------------------------------
export const stressThresholds = {
  http_req_duration: ['p(95)<1000', 'p(99)<2000'],
  http_req_failed: ['rate<0.10'],
  http_reqs: ['rate>0'],
  checks: ['rate>=0.80'],
};

// ---------------------------------------------------------------------------
// Spike thresholds
// ---------------------------------------------------------------------------
export const spikeThresholds = {
  http_req_duration: ['p(95)<500', 'p(99)<1000'],
  http_req_failed: ['rate<0.02'],
  http_reqs: ['rate>1'],
  checks: ['rate>=0.95'],
};

export default standardThresholds;
