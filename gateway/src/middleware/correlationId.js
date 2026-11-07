'use strict';

const { v4: uuidv4 } = require('uuid');

const HEADER = process.env.CORRELATION_ID_HEADER || 'X-Correlation-ID';

/**
 * Middleware: gắn Correlation ID vào mỗi request để hỗ trợ distributed tracing.
 * Nếu client đã gửi ID thì giữ nguyên, ngược lại tạo mới bằng UUID v4.
 */
function correlationId(req, res, next) {
  const id = req.headers[HEADER.toLowerCase()] || uuidv4();
  req.correlationId = id;
  res.setHeader(HEADER, id);
  next();
}

module.exports = correlationId;

