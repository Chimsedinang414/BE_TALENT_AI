'use strict';

const { createClient } = require('redis');

/**
 * Token Blacklist Middleware — checks Redis for revoked JWTs
 * before proxying the request to upstream services.
 *
 * Key patterns in Redis (written by auth-service):
 *   - blacklist:token:<jti>  → revoked specific token
 *   - blacklist:user:<userId> → all tokens for a locked user
 *
 * When a token is blacklisted, Gateway returns 401 immediately
 * with the standard error response format.
 */

let redisClient = null;
let redisReady = false;
let lastConnectFailedAt = 0;
const CONNECT_RETRY_COOLDOWN_MS = 10000;

/**
 * Initialize Redis connection lazily on first request.
 * Uses environment variables consistent with other services.
 */
async function getRedisClient() {
  if (redisClient && redisReady) {
    return redisClient;
  }

  if (redisClient) {
    // Connection in progress or reconnecting — wait a bit
    return null;
  }

  if (process.env.NODE_ENV === 'test' && !process.env.REDIS_HOST) {
    return null;
  }

  if (lastConnectFailedAt && Date.now() - lastConnectFailedAt < CONNECT_RETRY_COOLDOWN_MS) {
    return null;
  }

  const host = process.env.REDIS_HOST || 'localhost';
  const port = parseInt(process.env.REDIS_PORT || '6379', 10);
  const password = process.env.REDIS_PASSWORD || undefined;

  const url = password
    ? `redis://:${encodeURIComponent(password)}@${host}:${port}`
    : `redis://${host}:${port}`;

  const client = createClient({
    url,
    socket: {
      connectTimeout: 2000,
      reconnectStrategy: (retries) => {
        // [Fix H-04] Never stop reconnecting permanently; cap backoff at 5s so Redis recovers after restart
        return Math.min(200 * Math.pow(2, Math.min(retries, 5)), 5000);
      },
    },
  });
  redisClient = client;

  client.on('error', (err) => {
    console.error(JSON.stringify({
      level: 'error',
      message: `Redis blacklist client error: ${err.message}`,
      timestamp: new Date().toISOString(),
    }));
    if (redisClient === client) {
      redisReady = false;
    }
  });

  client.on('ready', () => {
    console.log(JSON.stringify({
      level: 'info',
      message: 'Redis blacklist client connected',
      timestamp: new Date().toISOString(),
    }));
    if (redisClient === client) {
      redisReady = true;
    }
  });

  client.on('end', () => {
    if (redisClient === client) {
      redisReady = false;
      redisClient = null;
    }
  });

  try {
    await client.connect();
    lastConnectFailedAt = 0;
  } catch (err) {
    lastConnectFailedAt = Date.now();
    console.error(JSON.stringify({
      level: 'error',
      message: `Failed to connect to Redis for blacklist: ${err.message}`,
      timestamp: new Date().toISOString(),
    }));
    if (redisClient === client) {
      redisClient = null;
      redisReady = false;
    }
  }

  return redisReady ? redisClient : null;
}

/**
 * Decode JWT payload WITHOUT verifying signature.
 * Gateway does not verify the JWT (downstream services do that).
 * We only need to read the jti and sub claims for blacklist lookup.
 *
 * @param {string} token - Raw JWT string
 * @returns {{ jti?: string, sub?: string } | null}
 */
function decodeJwtPayload(token) {
  try {
    const parts = token.split('.');
    if (parts.length !== 3) return null;

    const payload = Buffer.from(parts[1], 'base64url').toString('utf8');
    return JSON.parse(payload);
  } catch {
    return null;
  }
}

/**
 * Express middleware: check if the bearer token is blacklisted.
 *
 * Design decisions:
 * - If Redis is unavailable, reject authenticated requests rather than
 *   bypassing token revocation and account-lock checks.
 * - Only requests with an Authorization header are checked.
 * - Public endpoints (no Authorization header) pass through untouched.
 */
async function tokenBlacklist(req, res, next) {
  // Payment provider webhooks are public endpoints authenticated via HMAC signature, not user JWT
  const url = req.originalUrl || req.path || '';
  if (url === '/api/v1/webhooks' || url.startsWith('/api/v1/webhooks/')) {
    return next();
  }

  const authorization = req.headers.authorization;
  if (!authorization || !authorization.startsWith('Bearer ')) {
    return next();
  }

  const token = authorization.substring(7).trim();
  if (!token) {
    return next();
  }

  const payload = decodeJwtPayload(token);
  if (!payload) {
    // Let downstream service handle malformed tokens
    return next();
  }

  try {
    const client = await getRedisClient();
    if (!client) {
      return rejectTokenStatusUnavailable(req, res, 'redis-client-unavailable');
    }

    // Check token-level blacklist (logout)
    if (payload.jti) {
      const tokenBlacklisted = await client.get(`blacklist:token:${payload.jti}`);
      if (tokenBlacklisted) {
        return res.status(401).json({
          error: {
            code: 'SESSION_EXPIRED',
            message: 'Phiên đăng nhập đã hết hạn hoặc đã bị thu hồi',
            timestamp: new Date().toISOString(),
          },
        });
      }
    }

    // Check timestamp-based session revocation (lock / role change)
    if (payload.sub) {
      const revokedEpochRaw = await client.get(`revoked:user:${payload.sub}`);
      if (revokedEpochRaw !== null && revokedEpochRaw !== undefined) {
        const revokedEpoch = Number(revokedEpochRaw);
        if (!Number.isNaN(revokedEpoch) && (typeof payload.iat !== 'number' || payload.iat <= revokedEpoch)) {
          return res.status(401).json({
            error: {
              code: 'TOKEN_REVOKED',
              message: 'Phiên đăng nhập đã bị thu hồi',
              timestamp: new Date().toISOString(),
            },
          });
        }
      }

      // Legacy user-level blacklist check (account locked/disabled)
      const userBlacklisted = await client.get(`blacklist:user:${payload.sub}`);
      if (userBlacklisted) {
        return res.status(401).json({
          error: {
            code: 'SESSION_EXPIRED',
            message: 'Tài khoản đã bị khóa hoặc phiên đăng nhập không hợp lệ',
            timestamp: new Date().toISOString(),
          },
        });
      }
    }

    next();
  } catch (err) {
    console.error(JSON.stringify({
      level: 'error',
      correlationId: req.correlationId,
      message: `Token blacklist check failed: ${err.message}`,
      timestamp: new Date().toISOString(),
    }));
    return rejectTokenStatusUnavailable(req, res, 'redis-check-threw');
  }
}

function rejectTokenStatusUnavailable(req, res, reason) {
  console.warn(JSON.stringify({
    level: 'warn',
    correlationId: req.correlationId,
    message: 'Redis unavailable; failing closed for authenticated route',
    reason,
    timestamp: new Date().toISOString(),
  }));
  return res.status(503).json({
    error: {
      code: 'TOKEN_STATUS_UNAVAILABLE',
      message: 'Không thể xác thực trạng thái phiên đăng nhập lúc này',
      timestamp: new Date().toISOString(),
    },
  });
}

/**
 * Gracefully close Redis connection.
 * Called during process shutdown.
 */
async function closeRedisConnection() {
  if (redisClient) {
    try {
      await redisClient.quit();
    } catch {
      // Ignore close errors during shutdown
    }
    redisClient = null;
    redisReady = false;
  }
}

/**
 * Allow injecting a mock client for unit testing.
 * @param {object|null} client
 */
function setRedisClient(client) {
  redisClient = client;
  redisReady = client !== null;
  lastConnectFailedAt = 0;
}

module.exports = tokenBlacklist;
module.exports.closeRedisConnection = closeRedisConnection;
module.exports.setRedisClient = setRedisClient;
module.exports.getRedisClient = getRedisClient;
