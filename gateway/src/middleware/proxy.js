'use strict';

const { createProxyMiddleware } = require('http-proxy-middleware');

const DEFAULT_PROXY_TIMEOUT_MS = parseInt(process.env.GATEWAY_PROXY_TIMEOUT_MS || '80000', 10);
const DEFAULT_REQUEST_TIMEOUT_MS = parseInt(process.env.GATEWAY_REQUEST_TIMEOUT_MS || '85000', 10);
const CB_FAILURE_THRESHOLD = parseInt(process.env.GATEWAY_CB_FAILURE_THRESHOLD || '5', 10);
const CB_RESET_TIMEOUT_MS = parseInt(process.env.GATEWAY_CB_RESET_TIMEOUT_MS || '30000', 10);

const circuitBreakers = new Map();

function getOrCreateBreaker(target) {
  if (!circuitBreakers.has(target)) {
    circuitBreakers.set(target, {
      state: 'CLOSED',
      failures: 0,
      openedAt: 0,
    });
  }
  return circuitBreakers.get(target);
}

function recordSuccess(target) {
  const breaker = getOrCreateBreaker(target);
  breaker.state = 'CLOSED';
  breaker.failures = 0;
  breaker.openedAt = 0;
}

function recordFailure(target) {
  const breaker = getOrCreateBreaker(target);
  breaker.failures += 1;
  if (breaker.failures >= CB_FAILURE_THRESHOLD) {
    breaker.state = 'OPEN';
    breaker.openedAt = Date.now();
  }
}

function canAttemptRequest(target) {
  const breaker = getOrCreateBreaker(target);
  if (breaker.state === 'CLOSED') {
    return true;
  }
  if (breaker.state === 'OPEN') {
    if (Date.now() - breaker.openedAt >= CB_RESET_TIMEOUT_MS) {
      breaker.state = 'HALF_OPEN';
      return true;
    }
    return false;
  }
  return true;
}

function getCircuitBreakerStates() {
  const snapshot = {};
  for (const [target, info] of circuitBreakers.entries()) {
    snapshot[target] = {
      state: info.state,
      failures: info.failures,
    };
  }
  return snapshot;
}

function isTimeoutError(err) {
  const code = err && err.code;
  return code === 'ECONNABORTED' || code === 'ETIMEDOUT' || code === 'ESOCKETTIMEDOUT';
}

/**
 * Tạo proxy middleware cho một upstream service kèm timeout và circuit breaker.
 *
 * @param {string} target - URL của upstream service (vd: http://auth-service:3001)
 * @returns {import('express').RequestHandler}
 */
function createProxy(target, options = {}) {
  getOrCreateBreaker(target);

  const proxyMiddleware = createProxyMiddleware({
    target,
    changeOrigin: true,
    proxyTimeout: options.proxyTimeoutMs ?? DEFAULT_PROXY_TIMEOUT_MS,
    timeout: options.requestTimeoutMs ?? DEFAULT_REQUEST_TIMEOUT_MS,
    pathRewrite: (_path, req) => req.originalUrl,
    on: {
      proxyReq: (proxyReq, req) => {
        proxyReq.removeHeader('x-internal-secret');
        for (const headerName of Object.keys(req.headers || {})) {
          if (headerName.toLowerCase().startsWith('x-user-')) {
            proxyReq.removeHeader(headerName);
          }
        }
        if (req.jwtPayload && req.jwtPayload.sub) {
          proxyReq.setHeader('X-User-Id', String(req.jwtPayload.sub));
          if (Array.isArray(req.jwtPayload.roles)) {
            proxyReq.setHeader('X-User-Roles', req.jwtPayload.roles.join(','));
          }
        }

        if (req.correlationId) {
          proxyReq.setHeader(
            process.env.CORRELATION_ID_HEADER || 'X-Correlation-ID',
            req.correlationId,
          );
        }
      },
      proxyRes: (proxyRes) => {
        // 502 can come from upstream business adapters reporting an external dependency error
        // (e.g., payment-service -> MoMo/ZaloPay); only 503/504 indicate the upstream service itself is down.
        if (proxyRes.statusCode === 503 || proxyRes.statusCode === 504) {
          recordFailure(target);
        } else {
          recordSuccess(target);
        }
      },
      error: (err, req, res) => {
        recordFailure(target);

        console.error(JSON.stringify({
          level: 'error',
          correlationId: req.correlationId,
          target,
          code: err.code || 'PROXY_ERROR',
          message: `Proxy error -> ${target}: ${err.message}`,
          timestamp: new Date().toISOString(),
        }));

        if (!res.headersSent) {
          const timeout = isTimeoutError(err);
          res.status(timeout ? 504 : 503).json({
            error: {
              code: timeout ? 'GATEWAY_TIMEOUT' : 'SERVICE_UNAVAILABLE',
              message: timeout
                ? 'Yêu cầu tới service vượt quá thời gian chờ, vui lòng thử lại'
                : 'Service tạm thời không khả dụng, vui lòng thử lại sau',
              timestamp: new Date().toISOString(),
            },
          });
        }
      },
    },
  });

  return function circuitProtectedProxy(req, res, next) {
    if (!canAttemptRequest(target)) {
      return res.status(503).json({
        error: {
          code: 'SERVICE_UNAVAILABLE',
          message: 'Service đang quá tải hoặc tạm ngưng, vui lòng thử lại sau',
          timestamp: new Date().toISOString(),
        },
      });
    }
    return proxyMiddleware(req, res, next);
  };
}

module.exports = createProxy;
module.exports.getCircuitBreakerStates = getCircuitBreakerStates;
