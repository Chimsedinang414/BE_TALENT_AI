'use strict';

const USERS_KEY = 'active:users';
const GUESTS_KEY = 'active:guests';
const WINDOWS_MS = {
  '1m': 60 * 1000,
  '5m': 5 * 60 * 1000,
  '15m': 15 * 60 * 1000,
};
const MAX_WINDOW_MS = WINDOWS_MS['15m'];
const KEY_TTL_SECONDS = Math.ceil(MAX_WINDOW_MS / 1000) + 60;
const DEFAULT_THROTTLE_MS = 15 * 1000;
const DEFAULT_MAX_THROTTLE_ENTRIES = 10000;

const RECORD_LUA = `
redis.call('ZADD', KEYS[1], ARGV[1], ARGV[2])
redis.call('EXPIRE', KEYS[1], ARGV[3])
return 1
`;

const SNAPSHOT_LUA = `
local now = tonumber(ARGV[1])
local c1 = now - tonumber(ARGV[2])
local c5 = now - tonumber(ARGV[3])
local c15 = now - tonumber(ARGV[4])
redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', '(' .. c15)
redis.call('ZREMRANGEBYSCORE', KEYS[2], '-inf', '(' .. c15)
return {
  redis.call('ZCOUNT', KEYS[1], c1, '+inf'),
  redis.call('ZCOUNT', KEYS[1], c5, '+inf'),
  redis.call('ZCOUNT', KEYS[1], c15, '+inf'),
  redis.call('ZCOUNT', KEYS[2], c1, '+inf'),
  redis.call('ZCOUNT', KEYS[2], c5, '+inf'),
  redis.call('ZCOUNT', KEYS[2], c15, '+inf')
}
`;

function parsePositiveInt(value, fallback) {
  const parsed = Number.parseInt(String(value), 10);
  return Number.isNaN(parsed) || parsed <= 0 ? fallback : parsed;
}

function createUnavailableError(cause) {
  const err = new Error('Active user tracker Redis storage unavailable');
  err.code = 'MONITORING_STORAGE_UNAVAILABLE';
  err.statusCode = 503;
  err.cause = cause;
  return err;
}

function buildEmptyWindows() {
  return {
    '1m': { authenticated: 0, guests: 0, total: 0 },
    '5m': { authenticated: 0, guests: 0, total: 0 },
    '15m': { authenticated: 0, guests: 0, total: 0 },
  };
}

function shouldSkipRequest(req) {
  if (req.method === 'OPTIONS') return true;
  const url = req.originalUrl || req.path || '';
  return url === '/api/v1/webhooks'
    || url.startsWith('/api/v1/webhooks/')
    || url === '/health'
    || url === '/health/ready'
    || url === '/metrics';
}

function resolveIdentity(req) {
  const userId = req.jwtPayload?.sub;
  if (userId) {
    return { key: USERS_KEY, member: String(userId) };
  }
  const ip = req.ip || req.socket?.remoteAddress || 'unknown';
  return { key: GUESTS_KEY, member: String(ip) };
}

async function writeTouch(client, key, member, nowMs) {
  if (typeof client.eval === 'function') {
    await client.eval(RECORD_LUA, {
      keys: [key],
      arguments: [String(nowMs), member, String(KEY_TTL_SECONDS)],
    });
    return;
  }
  await client.zAdd(key, { score: nowMs, value: member });
  await client.expire(key, KEY_TTL_SECONDS);
}

async function readCounts(client, nowMs) {
  if (typeof client.eval === 'function') {
    const raw = await client.eval(SNAPSHOT_LUA, {
      keys: [USERS_KEY, GUESTS_KEY],
      arguments: [
        String(nowMs),
        String(WINDOWS_MS['1m']),
        String(WINDOWS_MS['5m']),
        String(WINDOWS_MS['15m']),
      ],
    });
    return raw.map((val) => Number(val) || 0);
  }
  const c1 = nowMs - WINDOWS_MS['1m'];
  const c5 = nowMs - WINDOWS_MS['5m'];
  const c15 = nowMs - MAX_WINDOW_MS;
  await Promise.all([
    client.zRemRangeByScore(USERS_KEY, '-inf', `(${c15}`),
    client.zRemRangeByScore(GUESTS_KEY, '-inf', `(${c15}`),
  ]);
  const counts = await Promise.all([
    client.zCount(USERS_KEY, c1, '+inf'),
    client.zCount(USERS_KEY, c5, '+inf'),
    client.zCount(USERS_KEY, c15, '+inf'),
    client.zCount(GUESTS_KEY, c1, '+inf'),
    client.zCount(GUESTS_KEY, c5, '+inf'),
    client.zCount(GUESTS_KEY, c15, '+inf'),
  ]);
  return counts.map((val) => Number(val) || 0);
}

/**
 * Create a lightweight, non-blocking Redis ZSET active-user tracker (1m / 5m / 15m).
 * Coalesces repeated touches per identity in memory so hot clients do not spam Redis.
 * Recording is strictly fail-open so Redis outages never disrupt request traffic.
 */
function createActiveUserTracker(options = {}) {
  const getRedisClient = options.getRedisClient;
  const now = options.now || (() => Date.now());
  const enabled = options.enabled ?? (process.env.GATEWAY_ACTIVE_USERS_ENABLED !== 'false');
  const throttleMs = parsePositiveInt(
    options.throttleMs ?? process.env.GATEWAY_ACTIVE_USERS_THROTTLE_MS,
    DEFAULT_THROTTLE_MS,
  );
  const maxThrottleEntries = parsePositiveInt(
    options.maxThrottleEntries,
    DEFAULT_MAX_THROTTLE_ENTRIES,
  );

  const lastTouchedAt = new Map();
  let cachedSnapshot = null;

  function shouldTouch(cacheKey, nowMs) {
    const prev = lastTouchedAt.get(cacheKey);
    if (prev !== undefined && nowMs - prev < throttleMs) {
      return false;
    }
    if (lastTouchedAt.size >= maxThrottleEntries) {
      lastTouchedAt.clear();
    }
    lastTouchedAt.set(cacheKey, nowMs);
    return true;
  }

  async function record(req) {
    if (!enabled || typeof getRedisClient !== 'function' || shouldSkipRequest(req)) {
      return;
    }
    const { key, member } = resolveIdentity(req);
    const nowMs = now();
    if (!shouldTouch(`${key}:${member}`, nowMs)) {
      return;
    }
    try {
      const client = await getRedisClient();
      if (!client) return;
      await writeTouch(client, key, member, nowMs);
    } catch {
      // Fail-open: tracking must never impact API availability or latency.
    }
  }

  function middleware(req, _res, next) {
    if (enabled) {
      record(req).catch(() => {});
    }
    return next();
  }

  async function getSnapshot(inFlightRequests = 0) {
    const nowMs = now();
    const timestamp = new Date(nowMs).toISOString();
    if (!enabled) {
      return { enabled: false, timestamp, inFlightRequests, windows: buildEmptyWindows() };
    }
    let client;
    try {
      client = typeof getRedisClient === 'function' ? await getRedisClient() : null;
    } catch (err) {
      throw createUnavailableError(err);
    }
    if (!client) {
      throw createUnavailableError(new Error('Redis client is not connected'));
    }
    try {
      const [u1, u5, u15, g1, g5, g15] = await readCounts(client, nowMs);
      const snapshot = {
        enabled: true,
        timestamp,
        inFlightRequests,
        windows: {
          '1m': { authenticated: u1, guests: g1, total: u1 + g1 },
          '5m': { authenticated: u5, guests: g5, total: u5 + g5 },
          '15m': { authenticated: u15, guests: g15, total: u15 + g15 },
        },
      };
      cachedSnapshot = snapshot;
      return snapshot;
    } catch (err) {
      throw createUnavailableError(err);
    }
  }

  return {
    middleware,
    record,
    getSnapshot,
    getCachedSnapshot: () => cachedSnapshot,
    isEnabled: () => enabled,
  };
}

module.exports = {
  createActiveUserTracker,
  USERS_KEY,
  GUESTS_KEY,
  WINDOWS_MS,
};
