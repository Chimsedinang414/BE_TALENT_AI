'use strict';

const { Router } = require('express');
const { routes, services } = require('../config/routes');
const createProxy = require('../middleware/proxy');

const router = Router();

// Ưu tiên route các endpoints phân tích AI sang ai-matching-service trước khi rơi vào profile/jobs
router.use('/api/v1/cvs/:id/analysis', createProxy(services.ai));
router.use('/api/v1/jobs/:id/analysis', createProxy(services.ai));

// Ưu tiên route recruiter job applications sang application-service trước khi rơi vào recruiter/jobs
router.use('/api/v1/recruiter/jobs/:id/applications', createProxy(services.app));

/**
 * Đăng ký tất cả proxy routes từ config.
 * Mỗi prefix được forward tới upstream service tương ứng.
 */
for (const { prefix, target } of routes) {
  const options = prefix === '/api/v1/matching' ? {
    proxyTimeoutMs: Number(process.env.GATEWAY_MATCHING_PROXY_TIMEOUT_MS || 270000),
    requestTimeoutMs: Number(process.env.GATEWAY_MATCHING_REQUEST_TIMEOUT_MS || 275000),
  } : {};
  router.use(prefix, createProxy(target, options));
}

/**
 * 404 handler — không có route nào khớp
 */
router.use((req, res) => {
  res.status(404).json({
    error: {
      code: 'NOT_FOUND',
      message: `Endpoint không tồn tại: ${req.method} ${req.originalUrl}`,
      timestamp: new Date().toISOString(),
    },
  });
});

module.exports = router;

