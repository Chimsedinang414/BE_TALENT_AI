'use strict';

const {
  AnomalyDetector,
  shouldRecordSystemLog,
  buildSystemLogEntry,
  stripQueryString,
} = require('../monitoring/anomalyDetector');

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

/**
 * Non-blocking gateway middleware that captures meaningful system logs and evaluates
 * anomaly rules on response finish. Errors are logged cleanly and never disrupt traffic.
 */
function createActivityMonitor(options = {}) {
  const enabled = options.enabled ?? process.env.GATEWAY_MONITORING_ENABLED !== 'false';
  const store = options.store;
  const detector = options.detector || new AnomalyDetector();
  const logger = options.logger || console;

  return function activityMonitorMiddleware(req, res, next) {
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

      const tasks = [];
      if (shouldRecordSystemLog(method, path, statusCode)) {
        tasks.push(store.indexSystemLog(buildSystemLogEntry(event)));
      }
      const alerts = detector.evaluate(event);
      for (const alert of alerts) {
        tasks.push(store.indexAnomalyAlert(alert));
      }

      if (tasks.length === 0) return;
      Promise.allSettled(tasks).then((results) => {
        for (const outcome of results) {
          if (outcome.status === 'rejected') {
            logger.warn(JSON.stringify({
              level: 'warn',
              message: 'Gateway monitoring persistence failed',
              error: outcome.reason?.message || 'unknown',
              correlationId: event.correlationId,
              timestamp: new Date().toISOString(),
            }));
          }
        }
      });
    });

    return next();
  };
}

module.exports = { createActivityMonitor };
