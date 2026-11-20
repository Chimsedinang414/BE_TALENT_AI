/**
 * @file reporter.js
 * @description k6 summary reporter helper for TalentAI performance tests.
 *
 * Provides logTestSummary(data) to be called inside handleSummary(data).
 * Outputs a formatted table of key metrics: p50, p95, p99, error rate,
 * throughput, and check pass rate.
 *
 * Usage inside any k6 scenario:
 *
 *   import { logTestSummary } from '../../helpers/reporter.js';
 *
 *   export function handleSummary(data) {
 *     return logTestSummary(data);
 *   }
 */

/**
 * Format a millisecond value to a human-readable string.
 * @param {number|undefined} ms
 * @returns {string}
 */
function fmtMs(ms) {
  if (ms === undefined || ms === null) return 'N/A';
  return `${ms.toFixed(2)} ms`;
}

/**
 * Format a rate (0–1) as a percentage string.
 * @param {number|undefined} rate
 * @returns {string}
 */
function fmtRate(rate) {
  if (rate === undefined || rate === null) return 'N/A';
  return `${(rate * 100).toFixed(3)}%`;
}

/**
 * Format a throughput value (req/s).
 * @param {number|undefined} rps
 * @returns {string}
 */
function fmtRps(rps) {
  if (rps === undefined || rps === null) return 'N/A';
  return `${rps.toFixed(2)} req/s`;
}

/**
 * Safely retrieve a nested metric value from k6 summary data.
 * @param {Object} data     - k6 handleSummary data object
 * @param {string} metric   - Metric name (e.g. 'http_req_duration')
 * @param {string} stat     - Statistic key (e.g. 'p(95)', 'rate', 'avg')
 * @returns {number|undefined}
 */
function getMetric(data, metric, stat) {
  try {
    return data.metrics[metric].values[stat];
  } catch (_) {
    return undefined;
  }
}

/**
 * Build an ASCII summary table and return the k6 handleSummary return object.
 *
 * @param {Object} data - k6 handleSummary data
 * @param {Object} [opts] - Optional configuration
 * @param {string} [opts.scenarioName] - Human-readable scenario label
 * @param {string} [opts.outputFile]   - If set, also write JSON to this path
 * @returns {Object} - k6 handleSummary return map (stdout + optional file)
 */
export function logTestSummary(data, opts = {}) {
  let scenarioName = 'TalentAI Performance Test';
  let slaP95Limit = 200;
  let slaP99Limit = 400;
  let slaErrorLimit = 0.005;

  if (typeof opts === 'string') {
    scenarioName = arguments.length > 2 ? `${opts} — ${arguments[2]}` : opts;
  } else if (opts && typeof opts === 'object') {
    scenarioName = opts.scenarioName || scenarioName;
    if (opts.slaP95 !== undefined) slaP95Limit = opts.slaP95;
    if (opts.slaP99 !== undefined) slaP99Limit = opts.slaP99;
    if (opts.slaError !== undefined) slaErrorLimit = opts.slaError;
  }

  const divider = '='.repeat(70);
  const thinLine = '-'.repeat(70);

  // ── HTTP Duration ──────────────────────────────────────────────────────────
  const p50  = getMetric(data, 'http_req_duration', 'med') ?? getMetric(data, 'http_req_duration', 'p(50)');
  const p95  = getMetric(data, 'http_req_duration', 'p(95)');
  const p99  = getMetric(data, 'http_req_duration', 'p(99)') ?? p95;
  const avg  = getMetric(data, 'http_req_duration', 'avg');
  const minD = getMetric(data, 'http_req_duration', 'min');
  const maxD = getMetric(data, 'http_req_duration', 'max');

  // ── Error / Check rates ────────────────────────────────────────────────────
  const errorRate = getMetric(data, 'http_req_failed', 'rate');
  const checkRate = getMetric(data, 'checks', 'rate');

  // ── Throughput ─────────────────────────────────────────────────────────────
  const reqRate   = getMetric(data, 'http_reqs', 'rate');
  const totalReqs = getMetric(data, 'http_reqs', 'count');

  // ── SLA Verdict ────────────────────────────────────────────────────────────
  const minRequiredReqs = (opts && opts.minReqs) || (scenarioName.toLowerCase().includes('smoke') ? 2 : 10);
  const hasExecutedRequests = typeof totalReqs === 'number' && totalReqs >= minRequiredReqs;
  const slaP95Pass    = hasExecutedRequests && p95   !== undefined && p95   < slaP95Limit;
  const slaP99Pass    = hasExecutedRequests && (p99   !== undefined ? p99   < slaP99Limit : true);
  const slaErrorPass  = hasExecutedRequests && errorRate !== undefined && errorRate <= slaErrorLimit;
  const slaCheckPass  = hasExecutedRequests && checkRate !== undefined && checkRate >= 0.90;
  const slaOverall    = hasExecutedRequests && slaP95Pass && slaP99Pass && slaErrorPass && slaCheckPass;

  let verdict = '❌  FAIL — One or more SLAs violated';
  if (!hasExecutedRequests) {
    verdict = `❌  FAIL — Insufficient HTTP requests executed (${totalReqs || 0} < ${minRequiredReqs} expected)`;
  } else if (!slaCheckPass) {
    verdict = `❌  FAIL — Check verification rate failed (${fmtRate(checkRate)} < 90.000%)`;
  } else if (slaOverall) {
    verdict = '✅  PASS — All SLAs met';
  }

  // Quét toàn bộ thresholds k6 (bao gồm custom thresholds như deadlock_count==0, 5xx==0)
  const failedThresholds = [];
  if (data && data.metrics) {
    for (const [name, m] of Object.entries(data.metrics)) {
      for (const [expr, t] of Object.entries(m.thresholds || {})) {
        if (!t.ok) failedThresholds.push(`${name}: ${expr}`);
      }
    }
  }
  if (failedThresholds.length > 0) {
    verdict = `❌  FAIL — thresholds crossed:\n    ${failedThresholds.join('\n    ')}`;
  }

  // ── Custom Trend Metrics (optional — e.g. cache tests) ────────────────────
  const coldP95 = getMetric(data, 'cold_cache_duration', 'p(95)');
  const warmP95 = getMetric(data, 'warm_cache_duration', 'p(95)');

  // ── Build Output String ────────────────────────────────────────────────────
  let output = `\n${divider}\n`;
  output += `  PERFORMANCE TEST SUMMARY — ${scenarioName}\n`;
  output += `${divider}\n\n`;

  output += `  VERDICT: ${verdict}\n\n`;

  output += `${thinLine}\n`;
  output += `  HTTP RESPONSE DURATION\n`;
  output += `${thinLine}\n`;
  output += `  Metric        Value           SLA Limit    Status\n`;
  output += `  ${'-'.repeat(60)}\n`;
  output += `  Avg           ${String(fmtMs(avg)).padEnd(16)}  —            —\n`;
  output += `  Min           ${String(fmtMs(minD)).padEnd(16)}  —            —\n`;
  output += `  Max           ${String(fmtMs(maxD)).padEnd(16)}  —            —\n`;
  output += `  p50           ${String(fmtMs(p50)).padEnd(16)}  —            —\n`;
  output += `  p95           ${String(fmtMs(p95)).padEnd(16)}  < ${String(slaP95Limit + ' ms').padEnd(10)} ${slaP95Pass ? '✅ PASS' : '❌ FAIL'}\n`;
  output += `  p99           ${String(fmtMs(p99)).padEnd(16)}  < ${String(slaP99Limit + ' ms').padEnd(10)} ${slaP99Pass ? '✅ PASS' : '❌ FAIL'}\n\n`;

  output += `${thinLine}\n`;
  output += `  RELIABILITY\n`;
  output += `${thinLine}\n`;
  output += `  Metric        Value           SLA Limit    Status\n`;
  output += `  ${'-'.repeat(60)}\n`;
  output += `  Error Rate    ${String(fmtRate(errorRate)).padEnd(16)}  < ${String(fmtRate(slaErrorLimit)).padEnd(10)} ${slaErrorPass ? '✅ PASS' : '❌ FAIL'}\n`;
  output += `  Check Rate    ${String(fmtRate(checkRate)).padEnd(16)}  —            —\n\n`;

  output += `${thinLine}\n`;
  output += `  THROUGHPUT\n`;
  output += `${thinLine}\n`;
  output += `  Total Reqs    ${String((totalReqs || 0)).padEnd(16)}\n`;
  output += `  Req/s         ${String(fmtRps(reqRate)).padEnd(16)}\n\n`;

  // Show cache comparison metrics if present
  if (coldP95 !== undefined || warmP95 !== undefined) {
    output += `${thinLine}\n`;
    output += `  CACHE COMPARISON (Custom Trends)\n`;
    output += `${thinLine}\n`;
    output += `  Cold Cache p95  ${String(fmtMs(coldP95)).padEnd(16)}  < 500 ms     ${coldP95 !== undefined && coldP95 < 500 ? '✅' : '❌'}\n`;
    output += `  Warm Cache p95  ${String(fmtMs(warmP95)).padEnd(16)}  < 50 ms      ${warmP95 !== undefined && warmP95 < 50 ? '✅' : '❌'}\n\n`;
  }

  output += `${divider}\n\n`;

  // ── Build return value ─────────────────────────────────────────────────────
  const result = {
    stdout: output,
  };

  // Optionally write JSON summary to file
  if (opts.outputFile) {
    result[opts.outputFile] = JSON.stringify(data, null, 2);
  }

  return result;
}

export default logTestSummary;
