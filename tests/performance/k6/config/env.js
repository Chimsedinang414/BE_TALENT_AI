/**
 * @file env.js
 * @description Centralized environment configuration for k6 performance tests.
 *              All values can be overridden at runtime via k6 --env flags.
 *
 * Usage:
 *   k6 run --env BASE_URL=https://staging.talentai.vn --env AUTH_EMAIL=test@example.com script.js
 */

/**
 * Base URL of the API Gateway.
 * Override at runtime: k6 run --env BASE_URL=http://your-host:port script.js
 * @type {string}
 */
export const BASE_URL = __ENV.BASE_URL || 'http://localhost:3000';

/**
 * Email used for authenticated candidate test scenarios.
 * Override at runtime: k6 run --env AUTH_EMAIL=perf_test@talentai.vn script.js
 * @type {string}
 */
export const AUTH_EMAIL = __ENV.AUTH_EMAIL || 'perf_test@talentai.vn';

/**
 * Password for the authenticated candidate test user.
 * Override at runtime: k6 run --env AUTH_PASSWORD=your_secure_pass script.js
 * @type {string}
 */
export const AUTH_PASSWORD = __ENV.AUTH_PASSWORD || 'PerfTest@2024!';

/**
 * Email used for HR / Recruiter test scenarios.
 * Override at runtime: k6 run --env RECRUITER_EMAIL=recruiter_test@talentai.vn script.js
 * @type {string}
 */
export const RECRUITER_EMAIL = __ENV.RECRUITER_EMAIL || 'recruiter_test@talentai.vn';

/**
 * Password for the recruiter test user.
 * Override at runtime: k6 run --env RECRUITER_PASSWORD=your_secure_pass script.js
 * @type {string}
 */
export const RECRUITER_PASSWORD = __ENV.RECRUITER_PASSWORD || 'RecruiterTest@2024!';

/**
 * Pre-seeded Job ID for apply scenarios.
 * If empty, tests will dynamically fetch open jobs from GET /api/v1/jobs.
 * @type {string}
 */
export const TEST_JOB_ID = __ENV.TEST_JOB_ID || '';

/**
 * Pre-seeded Resume ID for apply scenarios.
 * If empty, tests will dynamically upload a synthetic CV first.
 * @type {string}
 */
export const TEST_RESUME_ID = __ENV.TEST_RESUME_ID || '';

/**
 * Default request timeout in milliseconds.
 * @type {number}
 */
export const DEFAULT_TIMEOUT_MS = parseInt(__ENV.DEFAULT_TIMEOUT_MS || '30000', 10);

/**
 * Default think time (sleep) between iterations in seconds.
 * @type {number}
 */
export const DEFAULT_SLEEP_MIN = parseFloat(__ENV.DEFAULT_SLEEP_MIN || '0.5');
export const DEFAULT_SLEEP_MAX = parseFloat(__ENV.DEFAULT_SLEEP_MAX || '1.5');

/**
 * Common HTTP request parameters applied to all requests.
 */
export const DEFAULT_PARAMS = {
  timeout: `${DEFAULT_TIMEOUT_MS}ms`,
  headers: {
    'Content-Type': 'application/json',
    'Accept': 'application/json',
    'X-Test-Source': 'k6-performance-test',
  },
};

/**
 * Generates or retrieves deterministic credentials for Candidate VUs.
 * Defaults cleanly to AUTH_EMAIL unless individual CANDIDATE_EMAIL_{index} is set.
 *
 * @param {number} vuIndex - Zero-based or one-based VU index
 * @returns {{ email: string, password: string, displayName: string }}
 */
export function getCandidateCredentials(vuIndex) {
  const index = Math.max(1, parseInt(vuIndex || 1, 10));
  const customEmail = __ENV[`CANDIDATE_EMAIL_${index}`];
  const [localPart, domain] = AUTH_EMAIL.split('@');
  const defaultEmail = domain
    ? `${localPart.slice(0, 40)}+k6-candidate-${index}@${domain}`
    : AUTH_EMAIL;
  return {
    email: customEmail || defaultEmail,
    password: AUTH_PASSWORD,
    displayName: `Candidate VU ${index}`,
  };
}

/**
 * Generates or retrieves deterministic credentials for Recruiter VUs.
 * Defaults cleanly to RECRUITER_EMAIL unless individual RECRUITER_EMAIL_{index} is set.
 *
 * @param {number} vuIndex - Zero-based or one-based VU index
 * @returns {{ email: string, password: string, displayName: string }}
 */
export function getRecruiterCredentials(vuIndex) {
  const index = Math.max(1, parseInt(vuIndex || 1, 10));
  const customEmail = __ENV[`RECRUITER_EMAIL_${index}`];
  const [localPart, domain] = RECRUITER_EMAIL.split('@');
  const defaultEmail = domain
    ? `${localPart.slice(0, 40)}+k6-recruiter-${index}@${domain}`
    : RECRUITER_EMAIL;
  return {
    email: customEmail || defaultEmail,
    password: RECRUITER_PASSWORD,
    displayName: `Recruiter VU ${index}`,
  };
}

/**
 * List of preconfigured test accounts for quick reference.
 */
export const CV_TEST_ACCOUNTS = Array.from({ length: 20 }, (_, i) => getCandidateCredentials(i + 1));
export const RECRUITER_TEST_ACCOUNTS = Array.from({ length: 20 }, (_, i) => getRecruiterCredentials(i + 1));

/**
 * Full environment config object for convenience imports.
 */
export const ENV = {
  BASE_URL,
  AUTH_EMAIL,
  AUTH_PASSWORD,
  RECRUITER_EMAIL,
  RECRUITER_PASSWORD,
  TEST_JOB_ID,
  TEST_RESUME_ID,
  DEFAULT_TIMEOUT_MS,
  DEFAULT_SLEEP_MIN,
  DEFAULT_SLEEP_MAX,
  DEFAULT_PARAMS,
  getCandidateCredentials,
  getRecruiterCredentials,
  CV_TEST_ACCOUNTS,
  RECRUITER_TEST_ACCOUNTS,
};

export default ENV;
