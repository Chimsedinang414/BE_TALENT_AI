'use strict';

const { setRedisClient } = require('./tokenBlacklist');
const { createRateLimiter, createMultiRuleRateLimiter } = require('./redisRateLimit');

describe('redisRateLimit middleware', () => {
  let req;
  let res;
  let next;

  beforeEach(() => {
    req = {
      ip: '127.0.0.1',
      headers: {},
      socket: { remoteAddress: '127.0.0.1' },
    };
    res = {
      setHeader: jest.fn(),
      status: jest.fn().mockReturnThis(),
      json: jest.fn().mockReturnThis(),
    };
    next = jest.fn();
  });

  afterEach(() => {
    setRedisClient(null);
  });

  test('tracks counts in Redis by userId when jwtPayload is present and returns 429 on limit exceeded', async () => {
    let counter = 0;
    const mockRedis = {
      incr: jest.fn(async () => {
        counter += 1;
        return counter;
      }),
      pExpire: jest.fn(async () => 1),
      pTTL: jest.fn(async () => 59000),
    };
    setRedisClient(mockRedis);

    req.jwtPayload = { sub: 'user-42' };
    const limiter = createRateLimiter({
      prefix: 'rl:test',
      windowMs: 60000,
      max: 2,
      message: 'Too many requests',
    });

    await limiter(req, res, next);
    await limiter(req, res, next);
    expect(next).toHaveBeenCalledTimes(2);
    expect(mockRedis.incr).toHaveBeenCalledWith('rl:test:user:user-42');
    expect(mockRedis.pExpire).toHaveBeenCalledTimes(1);

    await limiter(req, res, next);
    expect(next).toHaveBeenCalledTimes(2);
    expect(res.status).toHaveBeenCalledWith(429);
    expect(res.json).toHaveBeenCalledWith(expect.objectContaining({
      error: expect.objectContaining({ code: 'TOO_MANY_REQUESTS' }),
    }));
  });

  test('falls back to in-memory limiter when Redis client is unavailable', async () => {
    setRedisClient(null);
    const limiter = createRateLimiter({
      prefix: 'rl:fallback',
      windowMs: 60000,
      max: 1,
      message: 'Too many requests',
    });

    await limiter(req, res, next);
    expect(next).toHaveBeenCalledTimes(1);
  });

  describe('atomic Lua script and multi-rule batching (G6)', () => {
    test('evaluates auth + global API buckets in a single Redis EVAL call and enforces strictest limit', async () => {
      const counters = new Map();
      const mockRedis = {
        eval: jest.fn(async (_script, { keys, arguments: args }) => {
          const out = [];
          for (let i = 0; i < keys.length; i += 1) {
            const nextVal = (counters.get(keys[i]) || 0) + 1;
            counters.set(keys[i], nextVal);
            out.push(nextVal, Number(args[i]));
          }
          return out;
        }),
        incr: jest.fn(),
      };
      setRedisClient(mockRedis);

      const limiter = createMultiRuleRateLimiter([
        {
          prefix: 'rl:auth',
          windowMs: 60000,
          max: 2,
          message: 'Auth limit exceeded',
          match: (r) => r.originalUrl.startsWith('/api/v1/auth/login'),
        },
        {
          prefix: 'rl:api',
          windowMs: 60000,
          max: 100,
          message: 'API limit exceeded',
        },
      ]);

      req.originalUrl = '/api/v1/auth/login';
      await limiter(req, res, next);
      await limiter(req, res, next);
      expect(next).toHaveBeenCalledTimes(2);
      expect(mockRedis.eval).toHaveBeenCalledTimes(2);
      expect(mockRedis.incr).not.toHaveBeenCalled();
      expect(mockRedis.eval.mock.calls[0][1]).toEqual({
        keys: ['rl:auth:ip:127.0.0.1', 'rl:api:ip:127.0.0.1'],
        arguments: ['60000', '60000'],
      });

      // 3rd request hits auth max=2 even though api max=100 is not exceeded
      await limiter(req, res, next);
      expect(next).toHaveBeenCalledTimes(2);
      expect(res.status).toHaveBeenCalledWith(429);
      expect(res.json).toHaveBeenCalledWith(expect.objectContaining({
        error: expect.objectContaining({
          code: 'TOO_MANY_REQUESTS',
          message: 'Auth limit exceeded',
        }),
      }));
    });

    test('falls back to sequential incr/pExpire/pTTL when GATEWAY_RATE_LIMIT_LUA_ENABLED=false (G6 rollback)', async () => {
      const prev = process.env.GATEWAY_RATE_LIMIT_LUA_ENABLED;
      process.env.GATEWAY_RATE_LIMIT_LUA_ENABLED = 'false';
      try {
        const mockRedis = {
          eval: jest.fn(),
          incr: jest.fn().mockResolvedValue(1),
          pExpire: jest.fn().mockResolvedValue(1),
          pTTL: jest.fn().mockResolvedValue(60000),
        };
        setRedisClient(mockRedis);

        const limiter = createRateLimiter({
          prefix: 'rl:rb',
          windowMs: 60000,
          max: 5,
          message: 'Too many requests',
        });

        await limiter(req, res, next);
        expect(next).toHaveBeenCalledTimes(1);
        expect(mockRedis.eval).not.toHaveBeenCalled();
        expect(mockRedis.incr).toHaveBeenCalledWith('rl:rb:ip:127.0.0.1');
      } finally {
        if (prev === undefined) delete process.env.GATEWAY_RATE_LIMIT_LUA_ENABLED;
        else process.env.GATEWAY_RATE_LIMIT_LUA_ENABLED = prev;
      }
    });

    test('falls back cleanly to in-memory limiter when Redis EVAL throws', async () => {
      const mockRedis = {
        eval: jest.fn().mockRejectedValue(new Error('NOSCRIPT')),
      };
      setRedisClient(mockRedis);

      const limiter = createRateLimiter({
        prefix: 'rl:err',
        windowMs: 60000,
        max: 5,
        message: 'Too many requests',
      });

      await limiter(req, res, next);
      expect(next).toHaveBeenCalledTimes(1);
    });
  });
});
