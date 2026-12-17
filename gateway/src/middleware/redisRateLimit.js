'use strict';

const rateLimit = require('express-rate-limit');
const { getRedisClient } = require('./tokenBlacklist');

/**
 * Atomic multi-bucket fixed-window Lua script (G6).
 * Increments and ensures expiry for 1..N rate-limit keys in a single Redis round-trip.
 *
 * KEYS = [key1, key2, ...]
 * ARGV = [windowMs1, windowMs2, ...]
 * Returns flat array: [count1, ttlMs1, count2, ttlMs2, ...]
 */
const MULTI_BUCKET_RATE_LIMIT_LUA = `
local results = {}
for i = 1, #KEYS do
  local windowMs = tonumber(ARGV[i])
  local current = redis.call('INCR', KEYS[i])
  local ttl = redis.call('PTTL', KEYS[i])
  if current == 1 or ttl < 0 then
    redis.call('PEXPIRE', KEYS[i], windowMs)
    ttl = windowMs
  end
  results[(i - 1) * 2 + 1] = current
  results[(i - 1) * 2 + 2] = ttl
end
return results
`;

function buildErrorBody(message) {
  return {
    error: {
      code: 'TOO_MANY_REQUESTS',
      message,
      timestamp: new Date().toISOString(),
    },
  };
}

function buildIdentity(req) {
  const clientIp = req.ip || req.socket?.remoteAddress || 'unknown';
  const userId = req.jwtPayload?.sub;
  return userId ? `user:${userId}` : `ip:${clientIp}`;
}

function prepareRule(rule) {
  const memoryFallback = rateLimit({
    windowMs: rule.windowMs,
    max: rule.max,
    standardHeaders: true,
    legacyHeaders: false,
    skip: rule.skip,
    message: buildErrorBody(rule.message),
  });
  return { ...rule, memoryFallback };
}

function runMemoryFallbacks(activeRules, req, res, next) {
  let idx = 0;
  function step(err) {
    if (err) return next(err);
    if (idx >= activeRules.length) return next();
    const currentRule = activeRules[idx];
    idx += 1;
    return currentRule.memoryFallback(req, res, step);
  }
  return step();
}

async function evaluateWithLua(client, activeRules, keys) {
  const args = activeRules.map((rule) => String(rule.windowMs));
  const raw = await client.eval(MULTI_BUCKET_RATE_LIMIT_LUA, {
    keys,
    arguments: args,
  });
  if (!Array.isArray(raw) || raw.length !== activeRules.length * 2) {
    throw new Error('Unexpected Redis Lua rate-limit response shape');
  }
  return activeRules.map((rule, i) => ({
    rule,
    current: Number(raw[i * 2]),
    ttlMs: Number(raw[i * 2 + 1]),
  }));
}

async function evaluateSequentially(client, activeRules, keys) {
  const outcomes = [];
  for (let i = 0; i < activeRules.length; i += 1) {
    const rule = activeRules[i];
    const key = keys[i];
    const current = await client.incr(key);
    if (current === 1 && typeof client.pExpire === 'function') {
      await client.pExpire(key, rule.windowMs);
    }
    const ttlMs = typeof client.pTTL === 'function' ? await client.pTTL(key) : rule.windowMs;
    outcomes.push({ rule, current, ttlMs });
  }
  return outcomes;
}

function applyOutcomes(outcomes, res, next) {
  let violated = null;
  let tightest = null;

  for (const item of outcomes) {
    const { rule, current, ttlMs } = item;
    const resetSeconds = Math.max(1, Math.ceil((ttlMs > 0 ? ttlMs : rule.windowMs) / 1000));
    const remaining = Math.max(0, rule.max - current);
    const enriched = { rule, current, remaining, resetSeconds };

    if (!violated && current > rule.max) {
      violated = enriched;
    }
    if (!tightest || remaining < tightest.remaining) {
      tightest = enriched;
    }
  }

  const headerTarget = violated || tightest;
  if (headerTarget) {
    res.setHeader('RateLimit-Limit', String(headerTarget.rule.max));
    res.setHeader('RateLimit-Remaining', String(headerTarget.remaining));
    res.setHeader('RateLimit-Reset', String(headerTarget.resetSeconds));
  }

  if (violated) {
    res.setHeader('Retry-After', String(violated.resetSeconds));
    return res.status(429).json(buildErrorBody(violated.rule.message));
  }

  return next();
}

/**
 * Create a multi-rule distributed rate limiter that evaluates all matching buckets
 * (e.g., auth + global API or admin + global API) in a single atomic Redis Lua call (G6).
 * Preserves exact key names, windows, thresholds, and in-memory fallback when Redis is unavailable.
 *
 * @param {Array<{ prefix: string, windowMs: number, max: number, message: string, match?: Function, skip?: Function }>} rules
 * @returns {import('express').RequestHandler}
 */
function createMultiRuleRateLimiter(rules) {
  const preparedRules = rules.map(prepareRule);

  return async function multiRuleRateLimiter(req, res, next) {
    const activeRules = preparedRules.filter(
      (rule) => (!rule.match || rule.match(req)) && (!rule.skip || !rule.skip(req)),
    );
    if (activeRules.length === 0) {
      return next();
    }

    let client = null;
    try {
      client = await getRedisClient();
    } catch {
      client = null;
    }

    const useLua = process.env.GATEWAY_RATE_LIMIT_LUA_ENABLED !== 'false';
    const canUseLua = Boolean(client && useLua && typeof client.eval === 'function');
    const canUseSequential = Boolean(client && typeof client.incr === 'function');

    if (!canUseLua && !canUseSequential) {
      return runMemoryFallbacks(activeRules, req, res, next);
    }

    const identity = buildIdentity(req);
    const keys = activeRules.map((rule) => `${rule.prefix}:${identity}`);

    try {
      const outcomes = canUseLua
        ? await evaluateWithLua(client, activeRules, keys)
        : await evaluateSequentially(client, activeRules, keys);
      return applyOutcomes(outcomes, res, next);
    } catch {
      return runMemoryFallbacks(activeRules, req, res, next);
    }
  };
}

/**
 * Create a single-bucket distributed rate-limiting middleware backed by Redis (Lua atomic
 * when available and enabled, with sequential and in-memory fallbacks).
 */
function createRateLimiter({ prefix, windowMs, max, message, skip }) {
  return createMultiRuleRateLimiter([{ prefix, windowMs, max, message, skip }]);
}

module.exports = {
  createRateLimiter,
  createMultiRuleRateLimiter,
  MULTI_BUCKET_RATE_LIMIT_LUA,
};
