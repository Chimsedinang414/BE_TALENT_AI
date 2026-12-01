'use strict';

const rateLimit = require('express-rate-limit');
const { getRedisClient } = require('./tokenBlacklist');

/**
 * Create a distributed rate-limiting middleware backed by Redis (atomic INCR + PEXPIRE),
 * with automatic fallback to in-memory express-rate-limit if Redis is unavailable.
 */
function createRateLimiter({ prefix, windowMs, max, message, skip }) {
  const errorBody = () => ({
    error: {
      code: 'TOO_MANY_REQUESTS',
      message,
      timestamp: new Date().toISOString(),
    },
  });

  const memoryFallback = rateLimit({
    windowMs,
    max,
    standardHeaders: true,
    legacyHeaders: false,
    skip,
    message: errorBody(),
  });

  return async function distributedRateLimiter(req, res, next) {
    if (skip && skip(req)) {
      return next();
    }

    let client = null;
    try {
      client = await getRedisClient();
    } catch {
      client = null;
    }

    if (!client || typeof client.incr !== 'function') {
      return memoryFallback(req, res, next);
    }

    const clientIp = req.ip || req.socket?.remoteAddress || 'unknown';
    const userId = req.jwtPayload?.sub;
    const identity = userId ? `user:${userId}` : `ip:${clientIp}`;
    const key = `${prefix}:${identity}`;

    try {
      const current = await client.incr(key);
      if (current === 1 && typeof client.pExpire === 'function') {
        await client.pExpire(key, windowMs);
      }

      const ttlMs = typeof client.pTTL === 'function' ? await client.pTTL(key) : windowMs;
      const resetSeconds = Math.max(1, Math.ceil((ttlMs > 0 ? ttlMs : windowMs) / 1000));
      const remaining = Math.max(0, max - current);

      res.setHeader('RateLimit-Limit', String(max));
      res.setHeader('RateLimit-Remaining', String(remaining));
      res.setHeader('RateLimit-Reset', String(resetSeconds));

      if (current > max) {
        res.setHeader('Retry-After', String(resetSeconds));
        return res.status(429).json(errorBody());
      }

      return next();
    } catch {
      return memoryFallback(req, res, next);
    }
  };
}

module.exports = { createRateLimiter };
