'use strict';

require('dotenv').config();

const express = require('express');
const http = require('http');
const helmet = require('helmet');
const cors = require('cors');
const morgan = require('morgan');

const correlationId = require('./middleware/correlationId');
const jwtVerify = require('./middleware/jwtVerify');
const tokenBlacklist = require('./middleware/tokenBlacklist');
const adminAuth = require('./middleware/adminAuth');
const { getRedisClient } = require('./middleware/tokenBlacklist');
const { createMultiRuleRateLimiter } = require('./middleware/redisRateLimit');
const { metricsMiddleware, renderPrometheusMetrics, getInFlightRequests } = require('./middleware/metrics');
const { getCircuitBreakerStates, destroyUpstreamAgents } = require('./middleware/proxy');
const { createResponseCompression } = require('./middleware/responseCompression');
const { MonitoringElasticsearchStore } = require('./monitoring/elasticsearchStore');
const { createActiveUserTracker } = require('./monitoring/activeUserTracker');
const { createActivityMonitor } = require('./middleware/activityMonitor');
const { createAdminMonitoringRouter } = require('./routes/adminMonitoring');
const errorHandler = require('./middleware/errorHandler');
const apiRoutes = require('./routes/index');
const documentationRoutes = require('./routes/documentation');
const attachNotificationWebSocketProxy = require('./middleware/notificationWebSocketProxy');

// ============================================================
// App Setup
// ============================================================
const app = express();
const PORT = parseInt(process.env.PORT || '3000', 10);
const NOTIFICATION_SERVICE_URL = process.env.NTF_SERVICE_URL || 'http://localhost:3007';
const CHAT_SERVICE_URL = process.env.CHAT_SERVICE_URL || 'http://localhost:3010';
const MAX_BODY_BYTES = parseInt(process.env.GATEWAY_MAX_BODY_BYTES || String(10 * 1024 * 1024), 10);

// Trust 1 reverse-proxy hop (Nginx / Cloudflare / ALB) so rate limiter uses real client IP
const trustProxyHops = parseInt(process.env.TRUST_PROXY || '1', 10);
app.set('trust proxy', Number.isNaN(trustProxyHops) ? 1 : trustProxyHops);

// ---- Security headers ----
app.use(helmet());

// ---- CORS ----
const rawOrigins = [process.env.FRONTEND_URL, process.env.CORS_ORIGINS]
  .filter(Boolean)
  .join(',') || 'http://localhost:3000';
const allowedOrigins = [...new Set(
  rawOrigins
    .split(',')
    .map((origin) => origin.trim())
    .filter(Boolean),
)];
app.use(cors({
  origin: allowedOrigins,
  credentials: true,
}));

// ---- Request logging (structured) ----
morgan.token('correlation-id', (req) => req.correlationId || '-');
app.use(morgan(':method :url :status :response-time ms — corr=:correlation-id', {
  skip: (req) => req.path === '/health' || req.path === '/health/ready' || req.path === '/metrics',
}));

// ---- Correlation ID, Compression, Metrics & Activity Monitor ----
const monitoringStore = new MonitoringElasticsearchStore();
const monitoringCaptureEnabled = process.env.GATEWAY_MONITORING_ENABLED === 'true'
  || (process.env.GATEWAY_MONITORING_ENABLED !== 'false' && process.env.NODE_ENV !== 'test');
const activityMonitor = createActivityMonitor({ store: monitoringStore, enabled: monitoringCaptureEnabled });
const activeUsersEnabled = process.env.GATEWAY_ACTIVE_USERS_ENABLED === 'true'
  || (process.env.GATEWAY_ACTIVE_USERS_ENABLED !== 'false' && process.env.NODE_ENV !== 'test');
const activeUserTracker = createActiveUserTracker({ getRedisClient, enabled: activeUsersEnabled });
app.use(correlationId);
app.use(createResponseCompression());
app.use(metricsMiddleware);
app.use(activityMonitor);

// ---- Payload Size Guard ----
app.use((req, res, next) => {
  const contentLength = parseInt(req.headers['content-length'] || '0', 10);
  if (!Number.isNaN(contentLength) && contentLength > MAX_BODY_BYTES) {
    return res.status(413).json({
      error: {
        code: 'PAYLOAD_TOO_LARGE',
        message: 'Kích thước dữ liệu gửi lên vượt quá giới hạn cho phép',
        timestamp: new Date().toISOString(),
      },
    });
  }
  return next();
});

// ---- JWT Signature & Expiration Verification ----
app.use('/api/', jwtVerify);
app.use('/api/', activeUserTracker.middleware);

// ---- Rate Limiting (Redis Lua multi-bucket atomic with in-memory fallback, G6) ----
const normalizeRequestPath = (req) => {
  const raw = req.originalUrl || req.path || '';
  const queryIdx = raw.indexOf('?');
  return queryIdx >= 0 ? raw.slice(0, queryIdx) : raw;
};

const matchesPrefix = (path, prefix) => path === prefix || path.startsWith(`${prefix}/`);

const AUTH_SENSITIVE_PREFIXES = [
  '/api/v1/auth/login',
  '/api/v1/auth/register',
  '/api/v1/auth/forgot-password',
  '/api/v1/auth/verify-otp',
  '/api/v1/auth/reset-password',
];

const isWebhookRequest = (req) => matchesPrefix(normalizeRequestPath(req), '/api/v1/webhooks');
const isAdminRequest = (req) => matchesPrefix(normalizeRequestPath(req), '/api/v1/admin');
const isAuthSensitiveRequest = (req) => {
  const path = normalizeRequestPath(req);
  return AUTH_SENSITIVE_PREFIXES.some((prefix) => matchesPrefix(path, prefix));
};

const windowMs = parseInt(process.env.GATEWAY_RATE_LIMIT_WINDOW_MS || '60000', 10);

const apiRateLimiter = createMultiRuleRateLimiter([
  {
    prefix: 'rl:webhook',
    windowMs,
    max: parseInt(process.env.GATEWAY_WEBHOOK_RATE_LIMIT_MAX || '1000', 10),
    message: 'Quá nhiều webhook request, vui lòng thử lại sau',
    match: isWebhookRequest,
  },
  {
    prefix: 'rl:admin',
    windowMs,
    max: parseInt(process.env.GATEWAY_ADMIN_RATE_LIMIT_MAX || '60', 10),
    message: 'Quá nhiều yêu cầu quản trị, vui lòng thử lại sau',
    match: isAdminRequest,
  },
  {
    prefix: 'rl:auth',
    windowMs,
    max: parseInt(process.env.GATEWAY_AUTH_RATE_LIMIT_MAX || '20', 10),
    message: 'Quá nhiều yêu cầu xác thực, vui lòng thử lại sau',
    match: isAuthSensitiveRequest,
  },
  {
    prefix: 'rl:api',
    windowMs,
    max: parseInt(process.env.GATEWAY_RATE_LIMIT_MAX || '100', 10),
    message: 'Quá nhiều request, vui lòng thử lại sau',
    skip: isWebhookRequest,
  },
]);

app.use('/api/', apiRateLimiter);

// ============================================================
// Health Checks & Prometheus Metrics
// ============================================================
app.get('/health', (_req, res) => {
  res.json({ status: 'ok', timestamp: new Date().toISOString() });
});

app.get('/health/ready', async (_req, res) => {
  let redisStatus = 'down';
  try {
    const client = await getRedisClient();
    if (client && typeof client.ping === 'function') {
      await client.ping();
      redisStatus = 'up';
    }
  } catch {
    redisStatus = 'down';
  }

  const circuits = getCircuitBreakerStates();
  const status = redisStatus === 'up' ? 'ready' : 'degraded';
  res.status(redisStatus === 'up' ? 200 : 503).json({
    status,
    redis: redisStatus,
    circuits,
    timestamp: new Date().toISOString(),
  });
});

app.get('/metrics', (_req, res) => {
  res.setHeader('Content-Type', 'text/plain; version=0.0.4; charset=utf-8');
  res.send(renderPrometheusMetrics(getCircuitBreakerStates(), activeUserTracker.getCachedSnapshot()));
});

// ============================================================
// Token Blacklist — reject revoked JWTs before proxying
// ============================================================
app.use('/api/', tokenBlacklist);

app.use('/api/v1/internal', (_req, res) => {
  res.status(404).json({
    error: {
      code: 'NOT_FOUND',
      message: 'Endpoint không tồn tại',
      timestamp: new Date().toISOString(),
    },
  });
});

// Enforce ADMIN role at Gateway edge when JWT_SECRET is configured
app.use('/api/v1/admin', (req, res, next) => {
  if (!process.env.JWT_SECRET) {
    return next();
  }
  return adminAuth(req, res, next);
});

// ============================================================
// Admin Monitoring & Proxy Routes
// ============================================================
app.use(createAdminMonitoringRouter(monitoringStore, activeUserTracker, getInFlightRequests));
app.use(documentationRoutes);
app.use(apiRoutes);

// ============================================================
// Global Error Handler (phải đặt sau tất cả routes)
// ============================================================
app.use(errorHandler);

// ============================================================
// Start Server
// ============================================================
if (require.main === module) {
  if (process.env.NODE_ENV === 'production' && !process.env.JWT_SECRET) {
    console.warn(JSON.stringify({
      level: 'warn',
      message: 'JWT_SECRET is not set — edge JWT signature verification is disabled',
      timestamp: new Date().toISOString(),
    }));
  }

  const server = http.createServer(app);
  // Keep upgraded WebSocket connections open; application heartbeats own liveness.
  server.timeout = 0;
  attachNotificationWebSocketProxy(server, {
    '/ws/notifications': NOTIFICATION_SERVICE_URL,
    '/ws/chat': CHAT_SERVICE_URL,
  });

  server.listen(PORT, () => {
    console.log(JSON.stringify({
      level: 'info',
      message: `API Gateway listening on port ${PORT}`,
      port: PORT,
      env: process.env.NODE_ENV || 'development',
      timestamp: new Date().toISOString(),
    }));
  });

  // Periodic Elasticsearch retention cleanup (every 6 hours) for gateway monitoring indices
  let retentionTimer = null;
  const retentionDays = parseInt(process.env.GATEWAY_MONITORING_RETENTION_DAYS || '30', 10);
  if (monitoringCaptureEnabled && !Number.isNaN(retentionDays) && retentionDays > 0) {
    retentionTimer = setInterval(() => {
      monitoringStore.pruneOlderThan(retentionDays).catch((err) => {
        console.warn(JSON.stringify({
          level: 'warn',
          message: 'Gateway monitoring retention cleanup failed',
          error: err.message,
          timestamp: new Date().toISOString(),
        }));
      });
    }, 6 * 60 * 60 * 1000);
    if (typeof retentionTimer.unref === 'function') retentionTimer.unref();
  }

  // Graceful shutdown
  process.on('SIGTERM', async () => {
    if (retentionTimer) clearInterval(retentionTimer);
    console.log(JSON.stringify({ level: 'info', message: 'SIGTERM received — shutting down gracefully' }));
    const { closeRedisConnection } = require('./middleware/tokenBlacklist');
    await activityMonitor.shutdown();
    destroyUpstreamAgents();
    await closeRedisConnection();
    server.close(() => process.exit(0));
  });
}

module.exports = app;
