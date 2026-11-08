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
 * Email used for authenticated test scenarios.
 * Override at runtime: k6 run --env AUTH_EMAIL=perf@talentai.vn script.js
 * @type {string}
 */
export const AUTH_EMAIL = __ENV.AUTH_EMAIL || 'perf_test@talentai.vn';

/**
 * Password for the authenticated test user.
 * Override at runtime: k6 run --env AUTH_PASSWORD=your_secure_pass script.js
 * @type {string}
 */
export const AUTH_PASSWORD = __ENV.AUTH_PASSWORD || 'PerfTest@2024!';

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
 * Full environment config object for convenience imports.
 */
export const ENV = {
  BASE_URL,
  AUTH_EMAIL,
  AUTH_PASSWORD,
  DEFAULT_TIMEOUT_MS,
  DEFAULT_SLEEP_MIN,
  DEFAULT_SLEEP_MAX,
  DEFAULT_PARAMS,
};

export default ENV;
