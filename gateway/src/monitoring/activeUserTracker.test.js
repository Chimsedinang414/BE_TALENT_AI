'use strict';

const EventEmitter = require('events');
const express = require('express');
const http = require('http');
const { createActiveUserTracker, USERS_KEY, GUESTS_KEY } = require('./activeUserTracker');
const { createAdminMonitoringRouter } = require('../routes/adminMonitoring');
const {
  metricsMiddleware,
  renderPrometheusMetrics,
  getInFlightRequests,
} = require('../middleware/metrics');

function createFakeZSetRedis() {
  const sets = new Map();
  let writeCount = 0;

  function ensure(key) {
    if (!sets.has(key)) sets.set(key, new Map());
    return sets.get(key);
  }

  return {
    getWriteCount: () => writeCount,
    async zAdd(key, { score, value }) {
      writeCount += 1;
      ensure(key).set(value, score);
      return 1;
    },
    async expire() {
      return 1;
    },
    async zRemRangeByScore(key, _min, maxExpr) {
      const exclusiveMax = Number(String(maxExpr).replace(/^\(/, ''));
      const map = ensure(key);
      for (const [member, score] of map.entries()) {
        if (score < exclusiveMax) map.delete(member);
      }
      return 1;
    },
    async zCount(key, minScore) {
      const map = ensure(key);
      let count = 0;
      for (const score of map.values()) {
        if (score >= minScore) count += 1;
      }
      return count;
    },
    getMembers: (key) => [...ensure(key).keys()],
  };
}

function getJson(port, path) {
  return new Promise((resolve, reject) => {
    http.get({ hostname: '127.0.0.1', port, path }, (res) => {
      const chunks = [];
      res.on('data', (c) => chunks.push(c));
      res.on('end', () => {
        resolve({ statusCode: res.statusCode, body: JSON.parse(Buffer.concat(chunks).toString('utf8')) });
      });
    }).on('error', reject);
  });
}

describe('activeUserTracker', () => {
  test('should track authenticated users and guests separately and skip webhooks/OPTIONS', async () => {
    const redis = createFakeZSetRedis();
    const nowMs = 1_700_000_000_000;
    const tracker = createActiveUserTracker({ getRedisClient: async () => redis, enabled: true, now: () => nowMs });

    await tracker.record({ method: 'GET', originalUrl: '/api/v1/jobs', jwtPayload: { sub: 'user-1' } });
    await tracker.record({ method: 'GET', originalUrl: '/api/v1/jobs', ip: '10.0.0.1' });
    await tracker.record({ method: 'POST', originalUrl: '/api/v1/webhooks/momo', ip: '10.0.0.9' });
    await tracker.record({ method: 'OPTIONS', originalUrl: '/api/v1/jobs', ip: '10.0.0.8' });

    expect(redis.getMembers(USERS_KEY)).toEqual(['user-1']);
    expect(redis.getMembers(GUESTS_KEY)).toEqual(['10.0.0.1']);
    expect(redis.getWriteCount()).toBe(2);
  });

  test('should coalesce repeated writes for the same identity within throttleMs', async () => {
    const redis = createFakeZSetRedis();
    let clock = 1_700_000_000_000;
    const tracker = createActiveUserTracker({
      getRedisClient: async () => redis,
      enabled: true,
      throttleMs: 15000,
      now: () => clock,
    });

    await tracker.record({ method: 'GET', originalUrl: '/api/v1/me', jwtPayload: { sub: 'user-1' } });
    clock += 5000;
    await tracker.record({ method: 'GET', originalUrl: '/api/v1/jobs', jwtPayload: { sub: 'user-1' } });
    expect(redis.getWriteCount()).toBe(1);

    clock += 15000;
    await tracker.record({ method: 'GET', originalUrl: '/api/v1/jobs', jwtPayload: { sub: 'user-1' } });
    expect(redis.getWriteCount()).toBe(2);
  });

  test('should compute 1m, 5m, 15m sliding windows and prune stale entries', async () => {
    const redis = createFakeZSetRedis();
    let clock = 1_700_000_000_000;
    const tracker = createActiveUserTracker({
      getRedisClient: async () => redis,
      enabled: true,
      throttleMs: 1,
      now: () => clock,
    });

    await tracker.record({ method: 'GET', originalUrl: '/api/v1/jobs', jwtPayload: { sub: 'stale-user' } });
    clock += 10 * 60 * 1000;
    await tracker.record({ method: 'GET', originalUrl: '/api/v1/jobs', jwtPayload: { sub: 'u-10m' } });
    clock += 6 * 60 * 1000;
    await tracker.record({ method: 'GET', originalUrl: '/api/v1/jobs', jwtPayload: { sub: 'u-3m' } });
    clock += 3 * 60 * 1000;
    await tracker.record({ method: 'GET', originalUrl: '/api/v1/jobs', jwtPayload: { sub: 'u-now' } });
    await tracker.record({ method: 'GET', originalUrl: '/api/v1/jobs', ip: '1.2.3.4' });

    const snapshot = await tracker.getSnapshot(2);
    expect(snapshot.enabled).toBe(true);
    expect(snapshot.inFlightRequests).toBe(2);
    expect(snapshot.windows).toEqual({
      '1m': { authenticated: 1, guests: 1, total: 2 },
      '5m': { authenticated: 2, guests: 1, total: 3 },
      '15m': { authenticated: 3, guests: 1, total: 4 },
    });
    expect(redis.getMembers(USERS_KEY)).not.toContain('stale-user');

    const prom = renderPrometheusMetrics({}, tracker.getCachedSnapshot());
    expect(prom).toContain('gateway_active_users{window="5m",type="total"} 3');
  });

  test('should fail open on record error and fail with 503 error on getSnapshot when Redis is down', async () => {
    const tracker = createActiveUserTracker({
      getRedisClient: async () => { throw new Error('ECONNREFUSED'); },
      enabled: true,
    });

    await expect(tracker.record({ method: 'GET', originalUrl: '/api/v1/jobs', ip: '1.1.1.1' })).resolves.toBeUndefined();
    await expect(tracker.getSnapshot()).rejects.toMatchObject({ code: 'MONITORING_STORAGE_UNAVAILABLE', statusCode: 503 });
  });

  test('should expose GET /api/v1/admin/active-users and return disabled zeros when disabled', async () => {
    const tracker = createActiveUserTracker({ enabled: false });
    const app = express();
    app.use(createAdminMonitoringRouter({}, tracker, () => 5));
    const server = app.listen(0, '127.0.0.1');
    await new Promise((resolve) => server.once('listening', resolve));
    try {
      const res = await getJson(server.address().port, '/api/v1/admin/active-users');
      expect(res.statusCode).toBe(200);
      expect(res.body.success).toBe(true);
      expect(res.body.data.enabled).toBe(false);
      expect(res.body.data.inFlightRequests).toBe(5);
      expect(res.body.data.windows['5m'].total).toBe(0);
    } finally {
      server.closeAllConnections();
      await new Promise((resolve) => server.close(resolve));
    }
  });

  test('should decrement inFlightRequests only once when both finish and close fire', () => {
    const before = getInFlightRequests();
    const res = new EventEmitter();
    res.statusCode = 200;
    metricsMiddleware({ method: 'GET', path: '/api/v1/jobs' }, res, () => {});
    expect(getInFlightRequests()).toBe(before + 1);
    res.emit('finish');
    res.emit('close');
    expect(getInFlightRequests()).toBe(before);
  });
});
