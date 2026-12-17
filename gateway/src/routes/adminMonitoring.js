'use strict';

const { Router } = require('express');
const { ANOMALY_TYPES, SEVERITIES, LOG_LEVELS, LOG_CATEGORIES } = require('../monitoring/anomalyDetector');

const MAX_PAGE = 499;
const MAX_SIZE = 100;
const DEFAULT_SIZE = 20;

function validationError(res, fieldErrors) {
  return res.status(400).json({
    error: {
      code: 'VALIDATION_FAILED',
      message: 'Tham số truy vấn không hợp lệ',
      timestamp: new Date().toISOString(),
      fieldErrors,
    },
  });
}

function parseInteger(raw, field, min, max, fallback, fieldErrors) {
  if (raw === undefined || raw === '') return fallback;
  const parsed = Number(raw);
  if (!Number.isInteger(parsed) || parsed < min || parsed > max) {
    fieldErrors.push({
      field,
      code: 'INVALID_RANGE',
      message: `${field} phải là số nguyên trong khoảng ${min}..${max}`,
    });
    return fallback;
  }
  return parsed;
}

function parseEnum(raw, field, allowed, fieldErrors) {
  if (raw === undefined || raw === '') return undefined;
  const normalized = String(raw).trim().toUpperCase();
  if (!allowed.includes(normalized)) {
    fieldErrors.push({
      field,
      code: 'INVALID_ENUM',
      message: `${field} phải thuộc một trong các giá trị: ${allowed.join(', ')}`,
    });
    return undefined;
  }
  return normalized;
}

function parseIsoDate(raw, field, fieldErrors) {
  if (raw === undefined || raw === '') return undefined;
  const value = String(raw).trim();
  const ms = Date.parse(value);
  if (Number.isNaN(ms)) {
    fieldErrors.push({
      field,
      code: 'INVALID_DATE',
      message: `${field} phải là chuỗi thời gian ISO-8601 hợp lệ`,
    });
    return undefined;
  }
  return new Date(ms).toISOString();
}

function parseOptionalString(raw, maxLen = 120) {
  if (raw === undefined || raw === null) return undefined;
  const trimmed = String(raw).trim();
  if (!trimmed) return undefined;
  return trimmed.slice(0, maxLen);
}

function parsePaginationAndRange(query, fieldErrors) {
  const page = parseInteger(query.page, 'page', 0, MAX_PAGE, 0, fieldErrors);
  const size = parseInteger(query.size, 'size', 1, MAX_SIZE, DEFAULT_SIZE, fieldErrors);
  const from = parseIsoDate(query.from, 'from', fieldErrors);
  const to = parseIsoDate(query.to, 'to', fieldErrors);
  if (from && to && Date.parse(from) > Date.parse(to)) {
    fieldErrors.push({ field: 'from', code: 'INVALID_RANGE', message: 'from phải nhỏ hơn hoặc bằng to' });
  }
  return { page, size, from, to };
}

function handleStoreError(res, err) {
  if (err && err.code === 'MONITORING_STORAGE_UNAVAILABLE') {
    return res.status(503).json({
      error: {
        code: 'DEPENDENCY_UNAVAILABLE',
        message: 'Nguồn dữ liệu giám sát tạm thời không khả dụng',
        timestamp: new Date().toISOString(),
      },
    });
  }
  return res.status(500).json({
    error: {
      code: 'INTERNAL_SERVER_ERROR',
      message: 'Lỗi hệ thống khi truy vấn dữ liệu giám sát',
      timestamp: new Date().toISOString(),
    },
  });
}

function createAdminMonitoringRouter(store, activeUserTracker = null, getInFlightRequests = () => 0) {
  const router = Router();

  router.get('/api/v1/admin/active-users', async (_req, res) => {
    if (!activeUserTracker) {
      return res.json({
        success: true,
        data: {
          enabled: false,
          timestamp: new Date().toISOString(),
          inFlightRequests: getInFlightRequests(),
          windows: {
            '1m': { authenticated: 0, guests: 0, total: 0 },
            '5m': { authenticated: 0, guests: 0, total: 0 },
            '15m': { authenticated: 0, guests: 0, total: 0 },
          },
        },
      });
    }
    try {
      const data = await activeUserTracker.getSnapshot(getInFlightRequests());
      return res.json({ success: true, data });
    } catch (err) {
      return handleStoreError(res, err);
    }
  });

  router.get('/api/v1/admin/system-logs', async (req, res) => {
    const fieldErrors = [];
    const { page, size, from, to } = parsePaginationAndRange(req.query, fieldErrors);
    const level = parseEnum(req.query.level, 'level', LOG_LEVELS, fieldErrors);
    const category = parseEnum(req.query.category, 'category', LOG_CATEGORIES, fieldErrors);
    const statusCode = req.query.statusCode !== undefined && req.query.statusCode !== ''
      ? parseInteger(req.query.statusCode, 'statusCode', 100, 599, undefined, fieldErrors)
      : undefined;
    const service = parseOptionalString(req.query.service, 64);
    const keyword = parseOptionalString(req.query.keyword, 120);

    if (fieldErrors.length > 0) return validationError(res, fieldErrors);

    try {
      const data = await store.searchSystemLogs({
        level, category, statusCode, service, keyword, from, to, page, size,
      });
      return res.json({ success: true, data });
    } catch (err) {
      return handleStoreError(res, err);
    }
  });

  router.get('/api/v1/admin/anomalies/summary', async (req, res) => {
    const fieldErrors = [];
    const from = parseIsoDate(req.query.from, 'from', fieldErrors);
    const to = parseIsoDate(req.query.to, 'to', fieldErrors);
    if (from && to && Date.parse(from) > Date.parse(to)) {
      fieldErrors.push({ field: 'from', code: 'INVALID_RANGE', message: 'from phải nhỏ hơn hoặc bằng to' });
    }
    const service = parseOptionalString(req.query.service, 64);
    if (fieldErrors.length > 0) return validationError(res, fieldErrors);

    try {
      const data = await store.summarizeAnomalies({ from, to, service });
      return res.json({ success: true, data });
    } catch (err) {
      return handleStoreError(res, err);
    }
  });

  router.get('/api/v1/admin/anomalies', async (req, res) => {
    const fieldErrors = [];
    const { page, size, from, to } = parsePaginationAndRange(req.query, fieldErrors);
    const severity = parseEnum(req.query.severity, 'severity', SEVERITIES, fieldErrors);
    const type = parseEnum(req.query.type, 'type', ANOMALY_TYPES, fieldErrors);
    const service = parseOptionalString(req.query.service, 64);
    const keyword = parseOptionalString(req.query.keyword, 120);

    if (fieldErrors.length > 0) return validationError(res, fieldErrors);

    try {
      const data = await store.searchAnomalies({
        severity, type, service, keyword, from, to, page, size,
      });
      return res.json({ success: true, data });
    } catch (err) {
      return handleStoreError(res, err);
    }
  });

  return router;
}

module.exports = { createAdminMonitoringRouter };
