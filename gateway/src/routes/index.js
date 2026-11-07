'use strict';

const { Router } = require('express');
const { routes } = require('../config/routes');
const createProxy = require('../middleware/proxy');

const router = Router();

/**
 * Đăng ký tất cả proxy routes từ config.
 * Mỗi prefix được forward tới upstream service tương ứng.
 */
for (const { prefix, target } of routes) {
  router.use(prefix, createProxy(target));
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

