'use strict';

const requestCounts = new Map();
let durationSumMs = 0;
let durationCount = 0;
let activityLogDropped = 0;

/**
 * Increment the dropped activity-log counter when the bulk queue reaches capacity (G5).
 *
 * @param {number} [count=1]
 */
function incrementActivityLogDropped(count = 1) {
  if (typeof count === 'number' && count > 0) {
    activityLogDropped += count;
  }
}

function getActivityLogDropped() {
  return activityLogDropped;
}

/**
 * Record HTTP request metrics for Prometheus scraping.
 */
function metricsMiddleware(req, res, next) {
  if (req.path === '/metrics' || req.path === '/health' || req.path === '/health/ready') {
    return next();
  }

  const startNs = process.hrtime.bigint();
  res.on('finish', () => {
    const durationMs = Number(process.hrtime.bigint() - startNs) / 1e6;
    const method = req.method || 'UNKNOWN';
    const status = String(res.statusCode || 0);
    const key = `${method}|${status}`;

    requestCounts.set(key, (requestCounts.get(key) || 0) + 1);
    durationSumMs += durationMs;
    durationCount += 1;
  });

  return next();
}

/**
 * Render Prometheus text exposition format metrics.
 */
function renderPrometheusMetrics(circuitStates = {}) {
  const lines = [
    '# HELP gateway_http_requests_total Total HTTP requests handled by API Gateway',
    '# TYPE gateway_http_requests_total counter',
  ];

  for (const [key, count] of requestCounts.entries()) {
    const [method, status] = key.split('|');
    lines.push(`gateway_http_requests_total{method="${method}",status="${status}"} ${count}`);
  }

  lines.push(
    '# HELP gateway_http_request_duration_ms_sum Total request duration in milliseconds',
    '# TYPE gateway_http_request_duration_ms_sum counter',
    `gateway_http_request_duration_ms_sum ${durationSumMs.toFixed(2)}`,
    '# HELP gateway_http_request_duration_ms_count Total measured requests',
    '# TYPE gateway_http_request_duration_ms_count counter',
    `gateway_http_request_duration_ms_count ${durationCount}`,
    '# HELP gateway_circuit_breaker_state Upstream circuit breaker state (0=CLOSED, 1=HALF_OPEN, 2=OPEN)',
    '# TYPE gateway_circuit_breaker_state gauge',
  );

  const stateCode = { CLOSED: 0, HALF_OPEN: 1, OPEN: 2 };
  for (const [target, info] of Object.entries(circuitStates)) {
    const code = stateCode[info.state] ?? 0;
    lines.push(`gateway_circuit_breaker_state{target="${target}"} ${code}`);
  }

  lines.push(
    '# HELP activity_log_dropped Total gateway activity logs dropped because the bulk queue was full',
    '# TYPE activity_log_dropped counter',
    `activity_log_dropped ${activityLogDropped}`,
  );

  return `${lines.join('\n')}\n`;
}

module.exports = {
  metricsMiddleware,
  renderPrometheusMetrics,
  incrementActivityLogDropped,
  getActivityLogDropped,
};
