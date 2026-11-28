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

  const host = process.env.REDIS_HOST || 'localhost';
  const port = parseInt(process.env.REDIS_PORT || '6379', 10);
  const password = process.env.REDIS_PASSWORD || undefined;

  const url = password
    ? `redis://:${encodeURIComponent(password)}@${host}:${port}`
    : `redis://${host}:${port}`;

  redisClient = createClient({
    url,
    socket: {
      connectTimeout: 2000,
      reconnectStrategy: (retries) => {
        if (retries > 3) {
          return false; // Stop reconnecting after 3 attempts
        }
        return Math.min(retries * 200, 1000);
      },
    },
  });

  redisClient.on('error', (err) => {
    console.error(JSON.stringify({
      level: 'error',
      message: `Redis blacklist client error: ${err.message}`,
      timestamp: new Date().toISOString(),
    }));
    redisReady = false;
  });

  redisClient.on('ready', () => {
    console.log(JSON.stringify({
      level: 'info',
      message: 'Redis blacklist client connected',
      timestamp: new Date().toISOString(),
    }));
    redisReady = true;
  });

  redisClient.on('end', () => {
    redisReady = false;
  });

  try {
    await redisClient.connect();
  } catch (err) {
    console.error(JSON.stringify({
      level: 'error',
      message: `Failed to connect to Redis for blacklist: ${err.message}`,
      timestamp: new Date().toISOString(),
    }));
    redisClient = null;
    redisReady = false;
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
 * - If Redis is unavailable, we ALLOW the request (fail-open) to avoid
 *   total service outage. Downstream services still verify JWT signatures.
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
      // Redis unavailable — fail-open to avoid total outage
      return next();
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

    // Check user-level blacklist (account locked/disabled)
    if (payload.sub) {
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
    // Fail-open: Redis error should not block legitimate requests
    next();
  }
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
}

module.exports = tokenBlacklist;
module.exports.closeRedisConnection = closeRedisConnection;
module.exports.setRedisClient = setRedisClient;
