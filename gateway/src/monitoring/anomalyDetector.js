'use strict';

const { v4: uuidv4 } = require('uuid');

const MAX_TRACKED_BUCKETS = 2000;
const DEFAULT_COOLDOWN_MS = 5 * 60 * 1000;

const ANOMALY_TYPES = Object.freeze([
  'AUTH_BRUTE_FORCE',
  'UNAUTHORIZED_ADMIN_ACCESS',
  'SERVER_ERROR_SPIKE',
  'WEBHOOK_ANOMALY',
  'RATE_LIMIT_ABUSE',
  'SUSPICIOUS_4XX_BURST',
]);

const SEVERITIES = Object.freeze(['HIGH', 'MEDIUM', 'LOW']);
const LOG_LEVELS = Object.freeze(['ERROR', 'WARN', 'INFO']);
const LOG_CATEGORIES = Object.freeze(['AUTH', 'ADMIN', 'SECURITY', 'PAYMENT', 'SYSTEM']);

const SERVICE_PREFIX_MAP = [
  ['/api/v1/admin/users', 'auth-service'],
  ['/api/v1/admin/companies', 'company-service'],
  ['/api/v1/admin/documents', 'company-service'],
  ['/api/v1/admin/industries', 'company-service'],
  ['/api/v1/admin/locations', 'company-service'],
  ['/api/v1/admin/reports', 'company-service'],
  ['/api/v1/admin/audit-logs', 'company-service'],
  ['/api/v1/admin/jobs', 'job-posting-service'],
  ['/api/v1/admin/job-categories', 'job-posting-service'],
  ['/api/v1/admin/orders', 'payment-service'],
  ['/api/v1/admin/blog', 'blog-service'],
  ['/api/v1/auth', 'auth-service'],
  ['/api/v1/me', 'auth-service'],
  ['/api/v1/candidate/interviews', 'application-service'],
  ['/api/v1/candidate', 'profile-service'],
  ['/api/v1/cvs', 'profile-service'],
  ['/api/v1/cv-templates', 'profile-service'],
  ['/api/v1/cv-documents', 'profile-service'],
  ['/api/v1/recruiter/company', 'company-service'],
  ['/api/v1/recruiter/jobs', 'job-posting-service'],
  ['/api/v1/companies', 'company-service'],
  ['/api/v1/industries', 'company-service'],
  ['/api/v1/locations', 'company-service'],
  ['/api/v1/reports', 'company-service'],
  ['/api/v1/jobs', 'job-posting-service'],
  ['/api/v1/saved-jobs', 'job-posting-service'],
  ['/api/v1/skills', 'job-posting-service'],
  ['/api/v1/job-categories', 'job-posting-service'],
  ['/api/v1/job-locations', 'job-posting-service'],
  ['/api/v1/applications', 'application-service'],
  ['/api/v1/recruiter', 'application-service'],
  ['/api/v1/matching', 'ai-matching-service'],
  ['/api/v1/analysis-tasks', 'ai-matching-service'],
  ['/api/v1/recommendations', 'ai-matching-service'],
  ['/api/v1/notifications', 'notification-service'],
  ['/api/v1/conversations', 'chat-service'],
  ['/api/v1/blog', 'blog-service'],
  ['/api/v1/payments', 'payment-service'],
  ['/api/v1/orders', 'payment-service'],
  ['/api/v1/webhooks', 'payment-service'],
  ['/api/v1/subscriptions', 'subscription-service'],
  ['/api/v1/plans', 'subscription-service'],
];

const IGNORED_PATH_PREFIXES = [
  '/health',
  '/metrics',
  '/docs',
  '/api/v1/admin/system-logs',
  '/api/v1/admin/anomalies',
];

function stripQueryString(rawUrl) {
  if (!rawUrl) return '/';
  const idx = rawUrl.indexOf('?');
  return idx === -1 ? rawUrl : rawUrl.slice(0, idx);
}

function resolveServiceName(path) {
  if (path.includes('/analysis')) return 'ai-matching-service';
  if (/^\/api\/v1\/recruiter\/jobs\/[^/]+\/applications/.test(path)) return 'application-service';
  for (const [prefix, service] of SERVICE_PREFIX_MAP) {
    if (path === prefix || path.startsWith(`${prefix}/`)) {
      return service;
    }
  }
  return 'api-gateway';
}

function resolveCategory(path, statusCode) {
  if (path.startsWith('/api/v1/admin')) return 'ADMIN';
  if (path.startsWith('/api/v1/auth') || path.startsWith('/api/v1/me')) return 'AUTH';
  if (path.startsWith('/api/v1/webhooks') || path.startsWith('/api/v1/payments') || path.startsWith('/api/v1/orders')) {
    return 'PAYMENT';
  }
  if (statusCode === 401 || statusCode === 403 || statusCode === 429) return 'SECURITY';
  return 'SYSTEM';
}

function resolveLevel(statusCode) {
  if (statusCode >= 500) return 'ERROR';
  if (statusCode >= 400) return 'WARN';
  return 'INFO';
}

function shouldIgnorePath(path) {
  return IGNORED_PATH_PREFIXES.some((prefix) => path === prefix || path.startsWith(`${prefix}/`));
}

function shouldRecordSystemLog(method, path, statusCode) {
  if (shouldIgnorePath(path)) return false;
  if (statusCode >= 400) return true;
  const isMutating = method === 'POST' || method === 'PUT' || method === 'PATCH' || method === 'DELETE';
  if (!isMutating) return false;
  return path.startsWith('/api/v1/admin')
    || path.startsWith('/api/v1/auth')
    || path.startsWith('/api/v1/webhooks')
    || path.startsWith('/api/v1/payments');
}

function buildSystemLogEntry(event) {
  const path = stripQueryString(event.path);
  const service = resolveServiceName(path);
  const level = resolveLevel(event.statusCode);
  const category = resolveCategory(path, event.statusCode);
  return {
    id: uuidv4(),
    timestamp: new Date(event.nowMs).toISOString(),
    level,
    service,
    category,
    method: event.method,
    path,
    statusCode: event.statusCode,
    durationMs: Math.max(0, Math.round(event.durationMs || 0)),
    actorId: event.actorId || null,
    actorRole: event.actorRole || null,
    ipAddress: event.ipAddress || 'unknown',
    correlationId: event.correlationId || null,
    message: `${event.method} ${path} -> ${event.statusCode} (${service})`,
  };
}

/**
 * Bounded in-memory sliding-window anomaly detector with cooldown deduplication.
 * Keeps memory usage O(MAX_TRACKED_BUCKETS) and avoids extra Redis round-trips per request.
 */
class AnomalyDetector {
  constructor(options = {}) {
    this.cooldownMs = options.cooldownMs ?? DEFAULT_COOLDOWN_MS;
    this.maxBuckets = options.maxBuckets ?? MAX_TRACKED_BUCKETS;
    this.rules = [
      {
        type: 'AUTH_BRUTE_FORCE',
        severity: 'HIGH',
        threshold: options.authBruteForceThreshold ?? 5,
        windowMs: options.authBruteForceWindowMs ?? 60_000,
        matches: (ev) => ev.path.startsWith('/api/v1/auth') && (ev.statusCode === 401 || ev.statusCode === 403),
        key: (ev) => `auth:${ev.ipAddress}`,
        summarize: (ev, count) => `Phát hiện ${count} lần xác thực thất bại liên tiếp từ IP ${ev.ipAddress}`,
      },
      {
        type: 'UNAUTHORIZED_ADMIN_ACCESS',
        severity: 'HIGH',
        threshold: options.adminUnauthorizedThreshold ?? 3,
        windowMs: options.adminUnauthorizedWindowMs ?? 300_000,
        matches: (ev) => ev.path.startsWith('/api/v1/admin') && (ev.statusCode === 401 || ev.statusCode === 403),
        key: (ev) => `admin:${ev.actorId || ev.ipAddress}`,
        summarize: (ev, count) => `Phát hiện ${count} lượt truy cập trái phép vào khu vực quản trị từ ${ev.ipAddress}`,
      },
      {
        type: 'SERVER_ERROR_SPIKE',
        severity: 'HIGH',
        threshold: options.serverErrorThreshold ?? 5,
        windowMs: options.serverErrorWindowMs ?? 60_000,
        matches: (ev) => ev.statusCode >= 500,
        key: (ev) => `5xx:${ev.service}`,
        summarize: (ev, count) => `Dịch vụ ${ev.service} phát sinh ${count} lỗi hệ thống (5xx) liên tiếp`,
      },
      {
        type: 'WEBHOOK_ANOMALY',
        severity: 'HIGH',
        threshold: options.webhookAnomalyThreshold ?? 3,
        windowMs: options.webhookAnomalyWindowMs ?? 300_000,
        matches: (ev) => ev.path.startsWith('/api/v1/webhooks') && (ev.statusCode === 400 || ev.statusCode === 401 || ev.statusCode === 403),
        key: (ev) => `webhook:${ev.ipAddress}`,
        summarize: (ev, count) => `Phát hiện ${count} webhook thanh toán không hợp lệ từ IP ${ev.ipAddress}`,
      },
      {
        type: 'RATE_LIMIT_ABUSE',
        severity: 'MEDIUM',
        threshold: options.rateLimitThreshold ?? 3,
        windowMs: options.rateLimitWindowMs ?? 60_000,
        matches: (ev) => ev.statusCode === 429,
        key: (ev) => `429:${ev.ipAddress}`,
        summarize: (ev, count) => `IP ${ev.ipAddress} vượt giới hạn tần suất (429) ${count} lần liên tiếp`,
      },
      {
        type: 'SUSPICIOUS_4XX_BURST',
        severity: 'LOW',
        threshold: options.clientErrorBurstThreshold ?? 15,
        windowMs: options.clientErrorBurstWindowMs ?? 60_000,
        matches: (ev) => (ev.statusCode === 400 || ev.statusCode === 404)
          && !ev.path.startsWith('/api/v1/auth')
          && !ev.path.startsWith('/api/v1/admin')
          && !ev.path.startsWith('/api/v1/webhooks'),
        key: (ev) => `4xx:${ev.ipAddress}`,
        summarize: (ev, count) => `IP ${ev.ipAddress} gửi ${count} yêu cầu lỗi (400/404) bất thường trong thời gian ngắn`,
      },
    ];
    this.windows = new Map();
    this.lastAlertAt = new Map();
  }

  evaluate(rawEvent) {
    const path = stripQueryString(rawEvent.path);
    if (shouldIgnorePath(path)) return [];

    const nowMs = rawEvent.nowMs ?? Date.now();
    const ev = {
      ...rawEvent,
      path,
      service: rawEvent.service || resolveServiceName(path),
      ipAddress: rawEvent.ipAddress || 'unknown',
    };

    const alerts = [];
    for (const rule of this.rules) {
      if (!rule.matches(ev)) continue;
      const bucketKey = `${rule.type}:${rule.key(ev)}`;
      const count = this._recordHit(bucketKey, nowMs, rule.windowMs);
      if (count < rule.threshold) continue;
      if (this._isInCooldown(bucketKey, nowMs)) continue;

      this.lastAlertAt.set(bucketKey, nowMs);
      this._enforceBounds();
      alerts.push({
        id: uuidv4(),
        detectedAt: new Date(nowMs).toISOString(),
        severity: rule.severity,
        type: rule.type,
        service: ev.service,
        sourceIp: ev.ipAddress,
        actorId: ev.actorId || null,
        path,
        occurrenceCount: count,
        windowSeconds: Math.round(rule.windowMs / 1000),
        summary: rule.summarize(ev, count),
        correlationId: ev.correlationId || null,
      });
    }
    return alerts;
  }

  _recordHit(bucketKey, nowMs, windowMs) {
    const cutoff = nowMs - windowMs;
    const timestamps = this.windows.get(bucketKey) || [];
    let firstValid = 0;
    while (firstValid < timestamps.length && timestamps[firstValid] < cutoff) {
      firstValid += 1;
    }
    const pruned = firstValid > 0 ? timestamps.slice(firstValid) : timestamps;
    pruned.push(nowMs);
    this.windows.set(bucketKey, pruned);
    this._enforceBounds();
    return pruned.length;
  }

  _isInCooldown(bucketKey, nowMs) {
    const last = this.lastAlertAt.get(bucketKey);
    return last !== undefined && nowMs - last < this.cooldownMs;
  }

  _enforceBounds() {
    if (this.windows.size > this.maxBuckets) {
      const oldestKey = this.windows.keys().next().value;
      if (oldestKey !== undefined) this.windows.delete(oldestKey);
    }
    if (this.lastAlertAt.size > this.maxBuckets) {
      const oldestKey = this.lastAlertAt.keys().next().value;
      if (oldestKey !== undefined) this.lastAlertAt.delete(oldestKey);
    }
  }
}

module.exports = {
  AnomalyDetector,
  ANOMALY_TYPES,
  SEVERITIES,
  LOG_LEVELS,
  LOG_CATEGORIES,
  stripQueryString,
  resolveServiceName,
  resolveCategory,
  resolveLevel,
  shouldRecordSystemLog,
  buildSystemLogEntry,
};
