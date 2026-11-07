'use strict';

/**
 * Global error handler cho Express.
 * Phải có đúng 4 tham số để Express nhận diện là error middleware.
 */
// eslint-disable-next-line no-unused-vars
function errorHandler(err, req, res, next) {
  const status = err.status || err.statusCode || 500;
  const correlationId = req.correlationId || 'unknown';

  // Log lỗi server-side (không log dữ liệu nhạy cảm)
  if (status >= 500) {
    console.error({
      level: 'error',
      correlationId,
      method: req.method,
      path: req.path,
      status,
      message: err.message,
    });
  }

  res.status(status).json({
    error: {
      code: err.code || (status === 503 ? 'SERVICE_UNAVAILABLE' : 'INTERNAL_SERVER_ERROR'),
      message: status < 500 ? err.message : 'Lỗi hệ thống, vui lòng thử lại sau',
      timestamp: new Date().toISOString(),
      correlationId,
    },
  });
}

module.exports = errorHandler;

