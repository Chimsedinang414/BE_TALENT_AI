'use strict';

const express = require('express');
const http = require('http');
const {
  AnomalyDetector,
  shouldRecordSystemLog,
  buildSystemLogEntry,
  resolveServiceName,
} = require('./anomalyDetector');
const { MonitoringElasticsearchStore } = require('./elasticsearchStore');
const { createActivityMonitor } = require('../middleware/activityMonitor');
const { createAdminMonitoringRouter } = require('../routes/adminMonitoring');

function startServer(app) {
  return new Promise((resolve) => {
    const server = http.createServer(app);
    server.listen(0, '127.0.0.1', () => {
      const { port } = server.address();
      resolve({ server, baseUrl: `http://127.0.0.1:${port}` });
    });
  });
}

function stopServer(server) {
  return new Promise((resolve) => server.close(resolve));
}

describe('AnomalyDetector & log classification', () => {
  it('should_triggerAuthBruteForceOnceAndRespectCooldown_when_fiveFailedLoginsOccur', () => {
    const detector = new AnomalyDetector({ cooldownMs: 60_000 });
    const baseTime = 1_700_000_000_000;

    for (let i = 0; i < 4; i += 1) {
      expect(detector.evaluate({
        nowMs: baseTime + i * 1000,
        path: '/api/v1/auth/login',
        statusCode: 401,
        ipAddress: '10.0.0.1',
      })).toHaveLength(0);
    }

    const alerts = detector.evaluate({
      nowMs: baseTime + 5000,
      path: '/api/v1/auth/login',
      statusCode: 401,
      ipAddress: '10.0.0.1',
    });
    expect(alerts).toHaveLength(1);
    expect(alerts[0]).toMatchObject({
      type: 'AUTH_BRUTE_FORCE',
      severity: 'HIGH',
      service: 'auth-service',
      sourceIp: '10.0.0.1',
      occurrenceCount: 5,
    });

    // Next attempt within cooldown is deduplicated
    expect(detector.evaluate({
      nowMs: baseTime + 6000,
      path: '/api/v1/auth/login',
      statusCode: 401,
      ipAddress: '10.0.0.1',
    })).toHaveLength(0);
  });

  it('should_detectServerErrorSpikeWebhookAndRateLimitAnomalies_when_thresholdsReached', () => {
    const detector = new AnomalyDetector({
      serverErrorThreshold: 2,
      webhookAnomalyThreshold: 2,
      rateLimitThreshold: 2,
      clientErrorBurstThreshold: 2,
      adminUnauthorizedThreshold: 2,
    });
    const t = 1_700_000_000_000;

    detector.evaluate({ nowMs: t, path: '/api/v1/jobs', statusCode: 503, ipAddress: '1.1.1.1' });
    const serverSpike = detector.evaluate({ nowMs: t + 100, path: '/api/v1/jobs', statusCode: 500, ipAddress: '1.1.1.2' });
    expect(serverSpike[0]).toMatchObject({ type: 'SERVER_ERROR_SPIKE', severity: 'HIGH', service: 'job-posting-service' });

    detector.evaluate({ nowMs: t, path: '/api/v1/webhooks/vnpay', statusCode: 403, ipAddress: '2.2.2.2' });
    const webhookAlert = detector.evaluate({ nowMs: t + 100, path: '/api/v1/webhooks/vnpay', statusCode: 400, ipAddress: '2.2.2.2' });
    expect(webhookAlert[0]).toMatchObject({ type: 'WEBHOOK_ANOMALY', severity: 'HIGH', service: 'payment-service' });

    detector.evaluate({ nowMs: t, path: '/api/v1/jobs', statusCode: 429, ipAddress: '3.3.3.3' });
    const rateAlert = detector.evaluate({ nowMs: t + 100, path: '/api/v1/jobs', statusCode: 429, ipAddress: '3.3.3.3' });
    expect(rateAlert[0]).toMatchObject({ type: 'RATE_LIMIT_ABUSE', severity: 'MEDIUM' });

    detector.evaluate({ nowMs: t, path: '/api/v1/jobs/missing', statusCode: 404, ipAddress: '4.4.4.4' });
    const burstAlert = detector.evaluate({ nowMs: t + 100, path: '/api/v1/jobs/missing2', statusCode: 404, ipAddress: '4.4.4.4' });
    expect(burstAlert[0]).toMatchObject({ type: 'SUSPICIOUS_4XX_BURST', severity: 'LOW' });

    detector.evaluate({ nowMs: t, path: '/api/v1/admin/users', statusCode: 403, ipAddress: '5.5.5.5', actorId: 'u-1' });
    const adminAlert = detector.evaluate({ nowMs: t + 100, path: '/api/v1/admin/jobs', statusCode: 403, ipAddress: '5.5.5.5', actorId: 'u-1' });
    expect(adminAlert[0]).toMatchObject({ type: 'UNAUTHORIZED_ADMIN_ACCESS', severity: 'HIGH' });
  });

  it('should_filterNoisyTrafficAndStripQueryStrings_when_buildingSystemLogs', () => {
    expect(shouldRecordSystemLog('GET', '/api/v1/jobs', 200)).toBe(false);
    expect(shouldRecordSystemLog('GET', '/health', 500)).toBe(false);
    expect(shouldRecordSystemLog('GET', '/api/v1/admin/system-logs', 500)).toBe(false);
    expect(shouldRecordSystemLog('GET', '/api/v1/admin/anomalies', 403)).toBe(false);
    expect(shouldRecordSystemLog('GET', '/api/v1/jobs', 500)).toBe(true);
    expect(shouldRecordSystemLog('POST', '/api/v1/admin/users/1/lock', 200)).toBe(true);
    expect(resolveServiceName('/api/v1/candidate/interviews')).toBe('application-service');

    const entry = buildSystemLogEntry({
      nowMs: Date.parse('2026-12-17T02:00:00Z'),
      method: 'POST',
      path: '/api/v1/auth/reset-password?token=secret-token',
      statusCode: 400,
      durationMs: 12.6,
      ipAddress: '127.0.0.1',
      correlationId: 'corr-1',
    });
    expect(entry.path).toBe('/api/v1/auth/reset-password');
    expect(entry.message).not.toContain('secret-token');
    expect(entry.level).toBe('WARN');
    expect(entry.category).toBe('AUTH');
    expect(entry.service).toBe('auth-service');
  });
});

describe('MonitoringElasticsearchStore', () => {
  it('should_initializeIndicesOnceAndReturnAggregatedSummary_when_searchingAnomalies', async () => {
    const calls = [];
    const fetchImpl = jest.fn(async (url, opts) => {
      calls.push({ url, method: opts.method, body: opts.body ? JSON.parse(opts.body) : null });
      if (opts.method === 'PUT') {
        return {
          status: 400,
          text: async () => JSON.stringify({ error: { type: 'resource_already_exists_exception' } }),
        };
      }
      return {
        status: 200,
        text: async () => JSON.stringify({
          hits: {
            total: { value: 2 },
            hits: [{ _source: { id: 'a-1', severity: 'HIGH', type: 'AUTH_BRUTE_FORCE' } }],
          },
          aggregations: {
            by_severity: {
              buckets: [
                { key: 'HIGH', doc_count: 1 },
                { key: 'MEDIUM', doc_count: 1 },
              ],
            },
          },
        }),
      };
    });

    const store = new MonitoringElasticsearchStore({ url: 'http://es:9200', fetchImpl });
    const result = await store.searchAnomalies({ severity: 'HIGH', page: 0, size: 20 });

    expect(result.totalElements).toBe(2);
    expect(result.content).toHaveLength(1);
    expect(result.summary).toEqual({
      total: 2,
      bySeverity: { HIGH: 1, MEDIUM: 1, LOW: 0 },
    });
    expect(calls.filter((c) => c.method === 'PUT')).toHaveLength(2);
  });

  it('should_throwUnavailableError_when_elasticsearchUnreachable', async () => {
    const fetchImpl = jest.fn(async () => {
      throw new Error('ECONNREFUSED');
    });
    const store = new MonitoringElasticsearchStore({ url: 'http://es:9200', fetchImpl });

    await expect(store.summarizeAnomalies({})).rejects.toMatchObject({
      code: 'MONITORING_STORAGE_UNAVAILABLE',
      statusCode: 503,
    });
  });
});

describe('Admin monitoring routes & activityMonitor middleware', () => {
  let server;
  let baseUrl;
  let mockStore;

  beforeEach(async () => {
    mockStore = {
      indexSystemLog: jest.fn(async () => {}),
      indexAnomalyAlert: jest.fn(async () => {}),
      searchSystemLogs: jest.fn(async () => ({
        content: [{ id: 'log-1', level: 'ERROR', service: 'job-posting-service' }],
        totalElements: 1,
        totalPages: 1,
        size: 20,
        number: 0,
        summary: { total: 1, byLevel: { ERROR: 1, WARN: 0, INFO: 0 } },
      })),
      searchAnomalies: jest.fn(async () => ({
        content: [{ id: 'al-1', severity: 'HIGH', type: 'AUTH_BRUTE_FORCE' }],
        totalElements: 1,
        totalPages: 1,
        size: 20,
        number: 0,
        summary: { total: 1, bySeverity: { HIGH: 1, MEDIUM: 0, LOW: 0 } },
      })),
      summarizeAnomalies: jest.fn(async () => ({
        total: 3,
        bySeverity: { HIGH: 2, MEDIUM: 1, LOW: 0 },
        byType: { AUTH_BRUTE_FORCE: 2, RATE_LIMIT_ABUSE: 1 },
      })),
    };

    const app = express();
    const detector = new AnomalyDetector({ authBruteForceThreshold: 2 });
    app.use(createActivityMonitor({ store: mockStore, enabled: true, detector, logger: { warn: jest.fn() } }));
    app.use(createAdminMonitoringRouter(mockStore));
    app.post('/api/v1/auth/login', (_req, res) => res.status(401).json({ error: { code: 'INVALID_CREDENTIALS' } }));

    ({ server, baseUrl } = await startServer(app));
  });

  afterEach(async () => {
    await stopServer(server);
  });

  it('should_returnLogsAnomaliesAndSummary_when_validQueryParamsProvided', async () => {
    const logsRes = await fetch(`${baseUrl}/api/v1/admin/system-logs?level=error&statusCode=500&page=0&size=10`);
    expect(logsRes.status).toBe(200);
    const logsBody = await logsRes.json();
    expect(logsBody.success).toBe(true);
    expect(logsBody.data.summary.byLevel.ERROR).toBe(1);
    expect(mockStore.searchSystemLogs).toHaveBeenCalledWith(expect.objectContaining({
      level: 'ERROR',
      statusCode: 500,
      page: 0,
      size: 10,
    }));

    const anomRes = await fetch(`${baseUrl}/api/v1/admin/anomalies?severity=high&type=AUTH_BRUTE_FORCE`);
    expect(anomRes.status).toBe(200);
    const anomBody = await anomRes.json();
    expect(anomBody.data.summary.bySeverity.HIGH).toBe(1);

    const sumRes = await fetch(`${baseUrl}/api/v1/admin/anomalies/summary`);
    expect(sumRes.status).toBe(200);
    const sumBody = await sumRes.json();
    expect(sumBody.data.byType.AUTH_BRUTE_FORCE).toBe(2);
  });

  it('should_return400ValidationFailed_when_queryParametersInvalid', async () => {
    const res = await fetch(`${baseUrl}/api/v1/admin/anomalies?severity=CRITICAL&size=500&from=2026-12-18T00:00:00Z&to=2026-12-17T00:00:00Z`);
    expect(res.status).toBe(400);
    const body = await res.json();
    expect(body.error.code).toBe('VALIDATION_FAILED');
    expect(body.error.fieldErrors.map((e) => e.field)).toEqual(expect.arrayContaining(['severity', 'size', 'from']));
  });

  it('should_return503DependencyUnavailable_when_storeUnavailable', async () => {
    const err = new Error('ES down');
    err.code = 'MONITORING_STORAGE_UNAVAILABLE';
    mockStore.searchAnomalies.mockRejectedValueOnce(err);

    const res = await fetch(`${baseUrl}/api/v1/admin/anomalies`);
    expect(res.status).toBe(503);
    const body = await res.json();
    expect(body.error.code).toBe('DEPENDENCY_UNAVAILABLE');
  });

  it('should_captureSystemLogsAndAnomalyAlertsAsynchronously_when_requestsFinish', async () => {
    const first = await fetch(`${baseUrl}/api/v1/auth/login`, { method: 'POST' });
    const second = await fetch(`${baseUrl}/api/v1/auth/login`, { method: 'POST' });
    expect(first.status).toBe(401);
    expect(second.status).toBe(401);

    await new Promise((resolve) => setTimeout(resolve, 50));
    expect(mockStore.indexSystemLog).toHaveBeenCalledTimes(2);
    expect(mockStore.indexAnomalyAlert).toHaveBeenCalledTimes(1);
    expect(mockStore.indexAnomalyAlert.mock.calls[0][0]).toMatchObject({
      type: 'AUTH_BRUTE_FORCE',
      severity: 'HIGH',
    });
  });
});
