'use strict';

const {
  AnomalyDetector,
  shouldRecordSystemLog,
  buildSystemLogEntry,
  stripQueryString,
} = require('../monitoring/anomalyDetector');
const { incrementActivityLogDropped } = require('./metrics');

const DEFAULT_FLUSH_INTERVAL_MS = 2000;
const DEFAULT_BATCH_SIZE = 50;
const DEFAULT_MAX_QUEUE_SIZE = 1000;

function extractActor(req) {
  const payload = req.jwtPayload;
  if (!payload || typeof payload !== 'object') {
    return { actorId: null, actorRole: null };
  }
  const actorId = payload.sub || payload.userId || null;
  const roles = Array.isArray(payload.roles) ? payload.roles : [];
  const actorRole = roles.length > 0 ? String(roles[0]) : null;
  return { actorId: actorId ? String(actorId) : null, actorRole };
}

function extractClientIp(req) {
  return req.ip || req.socket?.remoteAddress || 'unknown';
}

function parsePositiveInt(value, fallback) {
  const parsed = Number.parseInt(String(value), 10);
  return Number.isNaN(parsed) || parsed <= 0 ? fallback : parsed;
}

/**
 * Non-blocking gateway middleware that captures meaningful system logs and evaluates
 * anomaly rules on response finish. Buffers writes and flushes via Elasticsearch _bulk
 * (G5) when enabled and supported by the store; errors never disrupt traffic.
 */
function createActivityMonitor(options = {}) {
  const enabled = options.enabled ?? process.env.GATEWAY_MONITORING_ENABLED !== 'false';
  const store = options.store;
  const detector = options.detector || new AnomalyDetector();
  const logger = options.logger || console;

  const envBulkEnabled = process.env.GATEWAY_MONITORING_BULK_ENABLED !== 'false';
  const useBulk = Boolean(
    enabled
    && store
    && (options.bulkEnabled ?? envBulkEnabled)
    && typeof store.bulkIndex === 'function',
  );
  const flushIntervalMs = parsePositiveInt(
    options.flushIntervalMs ?? process.env.GATEWAY_MONITORING_FLUSH_INTERVAL_MS,
    DEFAULT_FLUSH_INTERVAL_MS,
  );
  const batchSize = parsePositiveInt(
    options.batchSize ?? process.env.GATEWAY_MONITORING_BATCH_SIZE,
    DEFAULT_BATCH_SIZE,
  );
  const maxQueueSize = parsePositiveInt(
    options.maxQueueSize ?? process.env.GATEWAY_MONITORING_MAX_QUEUE_SIZE,
    DEFAULT_MAX_QUEUE_SIZE,
  );

  const queue = [];
  let droppedCount = 0;
  let flushTimer = null;
  let activeFlush = null;

  function enqueueEntry(entry) {
    if (queue.length >= maxQueueSize) {
      queue.shift();
      droppedCount += 1;
      incrementActivityLogDropped(1);
    }
    queue.push(entry);
  }

  function ensureFlushTimer() {
    if (flushTimer || !useBulk) return;
    flushTimer = setInterval(() => {
      if (queue.length > 0) {
        flush().catch(() => {});
      }
    }, flushIntervalMs);
    if (typeof flushTimer.unref === 'function') {
      flushTimer.unref();
    }
  }

  async function drainQueue() {
    while (queue.length > 0) {
      const batch = queue.splice(0, batchSize);
      try {
        await store.bulkIndex(batch);
      } catch (err) {
        logger.warn(JSON.stringify({
          level: 'warn',
          message: 'Gateway monitoring bulk persistence failed',
          batchSize: batch.length,
          error: err?.message || 'unknown',
          timestamp: new Date().toISOString(),
        }));
        break;
      }
    }
  }

  async function flush() {
    if (!useBulk || queue.length === 0) {
      return;
    }
    if (activeFlush) {
      await activeFlush;
      if (queue.length === 0) return;
    }
    activeFlush = drainQueue().finally(() => {
      activeFlush = null;
    });
    await activeFlush;
  }

  async function shutdown() {
    if (flushTimer) {
      clearInterval(flushTimer);
      flushTimer = null;
    }
    await flush();
  }

  function persistImmediate(entries, correlationId) {
    const tasks = entries.map((entry) => (
      entry.kind === 'alert'
        ? store.indexAnomalyAlert(entry.doc)
        : store.indexSystemLog(entry.doc)
    ));
    Promise.allSettled(tasks).then((results) => {
      for (const outcome of results) {
        if (outcome.status === 'rejected') {
          logger.warn(JSON.stringify({
            level: 'warn',
            message: 'Gateway monitoring persistence failed',
            error: outcome.reason?.message || 'unknown',
            correlationId,
            timestamp: new Date().toISOString(),
          }));
        }
      }
    });
  }

  function activityMonitorMiddleware(req, res, next) {
    if (!enabled || !store) {
      return next();
    }

    const startNs = process.hrtime.bigint();
    res.on('finish', () => {
      const durationMs = Number(process.hrtime.bigint() - startNs) / 1e6;
      const nowMs = Date.now();
      const method = req.method || 'GET';
      const rawPath = req.originalUrl || req.path || '/';
      const path = stripQueryString(rawPath);
      const statusCode = res.statusCode || 0;
      const { actorId, actorRole } = extractActor(req);
      const event = {
        nowMs,
        method,
        path,
        statusCode,
        durationMs,
        actorId,
        actorRole,
        ipAddress: extractClientIp(req),
        correlationId: req.correlationId || null,
      };

      const entries = [];
      if (shouldRecordSystemLog(method, path, statusCode)) {
        entries.push({ kind: 'log', doc: buildSystemLogEntry(event) });
      }
      const alerts = detector.evaluate(event);
      for (const alert of alerts) {
        entries.push({ kind: 'alert', doc: alert });
      }

      if (entries.length === 0) return;

      if (!useBulk) {
        persistImmediate(entries, event.correlationId);
        return;
      }

      for (const entry of entries) {
        enqueueEntry(entry);
      }
      ensureFlushTimer();

      if (queue.length >= batchSize) {
        flush().catch(() => {});
      }
    });

    return next();
  }

  activityMonitorMiddleware.flush = flush;
  activityMonitorMiddleware.shutdown = shutdown;
  activityMonitorMiddleware.getStats = () => ({
    bulkEnabled: useBulk,
    queued: queue.length,
    dropped: droppedCount,
    batchSize,
    maxQueueSize,
    flushIntervalMs,
  });

  return activityMonitorMiddleware;
}

module.exports = { createActivityMonitor };
