'use strict';

require('dotenv').config();

const express = require('express');
const helmet = require('helmet');
const cors = require('cors');
const morgan = require('morgan');
const rateLimit = require('express-rate-limit');

const correlationId = require('./middleware/correlationId');
const tokenBlacklist = require('./middleware/tokenBlacklist');
const errorHandler = require('./middleware/errorHandler');
const apiRoutes = require('./routes/index');
const documentationRoutes = require('./routes/documentation');

// ============================================================
// App Setup
// ============================================================
const app = express();
const PORT = parseInt(process.env.PORT || '3000', 10);

// Trust 1 reverse-proxy hop (Nginx / Cloudflare / ALB) so express-rate-limit uses real client IP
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
    .filter(Boolean)
)];
app.use(cors({
  origin: allowedOrigins,
  credentials: true,
}));

// ---- Request logging (structured) ----
morgan.token('correlation-id', (req) => req.correlationId || '-');
app.use(morgan(':method :url :status :response-time ms — corr=:correlation-id', {
  skip: (req) => req.path === '/health',
}));

// ---- Correlation ID ----
app.use(correlationId);

// ---- Rate Limiting ----
const isWebhookRequest = (req) => {
  const url = req.originalUrl || req.path || '';
  return url === '/api/v1/webhooks' || url.startsWith('/api/v1/webhooks/');
};

const limiter = rateLimit({
  windowMs: parseInt(process.env.GATEWAY_RATE_LIMIT_WINDOW_MS || '60000', 10),
  max: parseInt(process.env.GATEWAY_RATE_LIMIT_MAX || '100', 10),
  standardHeaders: true,
  legacyHeaders: false,
  skip: isWebhookRequest,
  message: {
    error: {
      code: 'TOO_MANY_REQUESTS',
      message: 'Quá nhiều request, vui lòng thử lại sau',
      timestamp: new Date().toISOString(),
    },
  },
});

const webhookLimiter = rateLimit({
  windowMs: parseInt(process.env.GATEWAY_RATE_LIMIT_WINDOW_MS || '60000', 10),
  max: parseInt(process.env.GATEWAY_WEBHOOK_RATE_LIMIT_MAX || '1000', 10),
  standardHeaders: true,
  legacyHeaders: false,
  message: {
    error: {
      code: 'TOO_MANY_REQUESTS',
      message: 'Quá nhiều webhook request, vui lòng thử lại sau',
      timestamp: new Date().toISOString(),
    },
  },
});

app.use('/api/v1/webhooks', webhookLimiter);
app.use('/api/', limiter);

// ============================================================
// Health Check — phục vụ Docker HEALTHCHECK và load balancer
// ============================================================
app.get('/health', (_req, res) => {
  res.json({ status: 'ok', timestamp: new Date().toISOString() });
});

// ============================================================
// Token Blacklist — reject revoked JWTs before proxying
// ============================================================
app.use('/api/', tokenBlacklist);

// ============================================================
// Proxy Routes
// ============================================================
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
  app.listen(PORT, () => {
    console.log(JSON.stringify({
      level: 'info',
      message: `API Gateway listening on port ${PORT}`,
      port: PORT,
      env: process.env.NODE_ENV || 'development',
      timestamp: new Date().toISOString(),
    }));
  });

  // Graceful shutdown
  process.on('SIGTERM', async () => {
    console.log(JSON.stringify({ level: 'info', message: 'SIGTERM received — shutting down gracefully' }));
    const { closeRedisConnection } = require('./middleware/tokenBlacklist');
    await closeRedisConnection();
    process.exit(0);
  });
}

module.exports = app;

