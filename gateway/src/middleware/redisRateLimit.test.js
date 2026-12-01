'use strict';

const { setRedisClient } = require('./tokenBlacklist');
const { createRateLimiter } = require('./redisRateLimit');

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
});
