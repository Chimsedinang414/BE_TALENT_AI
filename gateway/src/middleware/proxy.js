'use strict';

const http = require('http');
const https = require('https');
const { createProxyMiddleware } = require('http-proxy-middleware');

const DEFAULT_PROXY_TIMEOUT_MS = parseInt(process.env.GATEWAY_PROXY_TIMEOUT_MS || '80000', 10);
const DEFAULT_REQUEST_TIMEOUT_MS = parseInt(process.env.GATEWAY_REQUEST_TIMEOUT_MS || '85000', 10);
const CB_FAILURE_THRESHOLD = parseInt(process.env.GATEWAY_CB_FAILURE_THRESHOLD || '5', 10);
const CB_RESET_TIMEOUT_MS = parseInt(process.env.GATEWAY_CB_RESET_TIMEOUT_MS || '30000', 10);

const UPSTREAM_KEEPALIVE_ENABLED = process.env.GATEWAY_UPSTREAM_KEEPALIVE !== 'false';
const UPSTREAM_MAX_SOCKETS = parseInt(process.env.GATEWAY_UPSTREAM_MAX_SOCKETS || '64', 10);
const UPSTREAM_MAX_FREE_SOCKETS = parseInt(process.env.GATEWAY_UPSTREAM_MAX_FREE_SOCKETS || '16', 10);
const UPSTREAM_KEEPALIVE_MS = parseInt(process.env.GATEWAY_UPSTREAM_KEEPALIVE_MS || '30000', 10);
// Kept below Node.js upstream default keepAliveTimeout (5000ms) and Tomcat default (20000ms)
// to avoid reusing sockets that the upstream server is about to close.
const UPSTREAM_FREE_SOCKET_TIMEOUT_MS = parseInt(
  process.env.GATEWAY_UPSTREAM_FREE_SOCKET_TIMEOUT_MS || '4000',
  10,
);
const FREE_TIMEOUT_HANDLER = Symbol('gatewayFreeSocketTimeoutHandler');

/**
 * Create a shared keep-alive HTTP/HTTPS agent with idle socket expiration.
 *
 * @param {typeof http.Agent | typeof https.Agent} AgentCtor
 * @returns {http.Agent | https.Agent}
 */
function createKeepAliveAgent(AgentCtor) {
  const agent = new AgentCtor({
    keepAlive: true,
    keepAliveMsecs: UPSTREAM_KEEPALIVE_MS,
    maxSockets: UPSTREAM_MAX_SOCKETS,
    maxFreeSockets: UPSTREAM_MAX_FREE_SOCKETS,
    scheduling: 'lifo',
  });

  if (UPSTREAM_FREE_SOCKET_TIMEOUT_MS > 0) {
    agent.keepSocketAlive = function keepSocketAliveWithTimeout(socket) {
      const kept = AgentCtor.prototype.keepSocketAlive.call(this, socket);
      if (kept && socket && !socket.destroyed) {
        const onFreeTimeout = () => {
          socket.destroy();
        };
        socket[FREE_TIMEOUT_HANDLER] = onFreeTimeout;
        socket.setTimeout(UPSTREAM_FREE_SOCKET_TIMEOUT_MS, onFreeTimeout);
      }
      return kept;
    };

    agent.reuseSocket = function reuseSocketClearTimeout(socket, request) {
      if (socket && socket[FREE_TIMEOUT_HANDLER]) {
        socket.removeListener('timeout', socket[FREE_TIMEOUT_HANDLER]);
        delete socket[FREE_TIMEOUT_HANDLER];
        socket.setTimeout(0);
      }
      return AgentCtor.prototype.reuseSocket.call(this, socket, request);
    };
  }

  return agent;
}

const sharedHttpAgent = UPSTREAM_KEEPALIVE_ENABLED ? createKeepAliveAgent(http.Agent) : null;
const sharedHttpsAgent = UPSTREAM_KEEPALIVE_ENABLED ? createKeepAliveAgent(https.Agent) : null;

function resolveUpstreamAgent(target, options) {
  if (options && options.agent !== undefined) {
    return options.agent;
  }
  if (!UPSTREAM_KEEPALIVE_ENABLED) {
    return undefined;
  }
  return String(target || '').toLowerCase().startsWith('https:')
    ? sharedHttpsAgent
    : sharedHttpAgent;
}

function getUpstreamAgents() {
  return {
    enabled: UPSTREAM_KEEPALIVE_ENABLED,
    http: sharedHttpAgent,
    https: sharedHttpsAgent,
    freeSocketTimeoutMs: UPSTREAM_FREE_SOCKET_TIMEOUT_MS,
  };
}

function destroyUpstreamAgents() {
  if (sharedHttpAgent) sharedHttpAgent.destroy();
  if (sharedHttpsAgent) sharedHttpsAgent.destroy();
}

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
  const agent = resolveUpstreamAgent(target, options);

  const proxyConfig = {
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
  };

  if (agent) {
    proxyConfig.agent = agent;
  }

  const proxyMiddleware = createProxyMiddleware(proxyConfig);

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
module.exports.getUpstreamAgents = getUpstreamAgents;
module.exports.destroyUpstreamAgents = destroyUpstreamAgents;
