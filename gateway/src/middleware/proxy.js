'use strict';

const { createProxyMiddleware } = require('http-proxy-middleware');

/**
 * Tạo proxy middleware cho một upstream service.
 *
 * @param {string} target - URL của upstream service (vd: http://auth-service:3001)
 * @returns {import('http-proxy-middleware').RequestHandler}
 */
function createProxy(target) {
  return createProxyMiddleware({
    target,
    changeOrigin: true,
    pathRewrite: (path, req) => req.originalUrl,
    // Gắn Correlation ID vào request gửi lên upstream
    on: {
      proxyReq: (proxyReq, req) => {
        // Strip internal-only headers from external clients (defense-in-depth)
        proxyReq.removeHeader('x-internal-secret');

        if (req.correlationId) {
          proxyReq.setHeader(
            process.env.CORRELATION_ID_HEADER || 'X-Correlation-ID',
            req.correlationId,
          );
        }
      },
      error: (err, req, res) => {
        console.error({
          level: 'error',
          correlationId: req.correlationId,
          target,
          message: `Proxy error → ${target}: ${err.message}`,
        });

        // Chỉ gửi response nếu chưa gửi (tránh double-send)
        if (!res.headersSent) {
          res.status(503).json({
            error: {
              code: 'SERVICE_UNAVAILABLE',
              message: 'Service tạm thời không khả dụng, vui lòng thử lại sau',
              timestamp: new Date().toISOString(),
            },
          });
        }
      },
    },
  });
}

module.exports = createProxy;

