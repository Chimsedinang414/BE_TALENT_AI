'use strict';

const tokenBlacklist = require('./tokenBlacklist');
const { setRedisClient } = tokenBlacklist;

describe('tokenBlacklist middleware', () => {
  let req;
  let res;
  let next;
  let mockRedis;

  beforeEach(() => {
    req = {
      headers: {},
      correlationId: 'test-corr-id',
    };
    res = {
      status: jest.fn().mockReturnThis(),
      json: jest.fn().mockReturnThis(),
    };
    next = jest.fn();
    mockRedis = {
      get: jest.fn().mockResolvedValue(null),
    };
    setRedisClient(mockRedis);
  });

  afterAll(() => {
    setRedisClient(null);
  });

  test('should pass through when no Authorization header is present', async () => {
    await tokenBlacklist(req, res, next);
    expect(next).toHaveBeenCalledTimes(1);
    expect(res.status).not.toHaveBeenCalled();
    expect(mockRedis.get).not.toHaveBeenCalled();
  });

  test('should pass through when Authorization is not Bearer', async () => {
    req.headers.authorization = 'Basic dXNlcjpwYXNz';
    await tokenBlacklist(req, res, next);
    expect(next).toHaveBeenCalledTimes(1);
    expect(res.status).not.toHaveBeenCalled();
  });

  test('should pass through when token payload is not valid base64 JSON', async () => {
    req.headers.authorization = 'Bearer invalid-token';
    await tokenBlacklist(req, res, next);
    expect(next).toHaveBeenCalledTimes(1);
    expect(res.status).not.toHaveBeenCalled();
  });

  test('should pass through when token and user are not blacklisted', async () => {
    const payload = Buffer.from(JSON.stringify({
      sub: '123e4567-e89b-12d3-a456-426614174000',
      jti: 'token-jti-123',
    })).toString('base64url');
    req.headers.authorization = `Bearer header.${payload}.signature`;

    mockRedis.get.mockResolvedValue(null);

    await tokenBlacklist(req, res, next);
    expect(next).toHaveBeenCalledTimes(1);
    expect(res.status).not.toHaveBeenCalled();
    expect(mockRedis.get).toHaveBeenCalledWith('blacklist:token:token-jti-123');
    expect(mockRedis.get).toHaveBeenCalledWith('blacklist:user:123e4567-e89b-12d3-a456-426614174000');
  });

  test('should return 401 SESSION_EXPIRED when token JTI is blacklisted', async () => {
    const payload = Buffer.from(JSON.stringify({
      sub: '123e4567-e89b-12d3-a456-426614174000',
      jti: 'revoked-token-jti',
    })).toString('base64url');
    req.headers.authorization = `Bearer header.${payload}.signature`;

    mockRedis.get.mockImplementation(async (key) => {
      if (key === 'blacklist:token:revoked-token-jti') return 'revoked';
      return null;
    });

    await tokenBlacklist(req, res, next);
    expect(next).not.toHaveBeenCalled();
    expect(res.status).toHaveBeenCalledWith(401);
    expect(res.json).toHaveBeenCalledWith(expect.objectContaining({
      error: expect.objectContaining({
        code: 'SESSION_EXPIRED',
        message: expect.any(String),
      }),
    }));
  });

  test('should return 401 SESSION_EXPIRED when user ID is blacklisted', async () => {
    const payload = Buffer.from(JSON.stringify({
      sub: 'locked-user-uuid',
      jti: 'some-token-jti',
    })).toString('base64url');
    req.headers.authorization = `Bearer header.${payload}.signature`;

    mockRedis.get.mockImplementation(async (key) => {
      if (key === 'blacklist:user:locked-user-uuid') return 'locked';
      return null;
    });

    await tokenBlacklist(req, res, next);
    expect(next).not.toHaveBeenCalled();
    expect(res.status).toHaveBeenCalledWith(401);
    expect(res.json).toHaveBeenCalledWith(expect.objectContaining({
      error: expect.objectContaining({
        code: 'SESSION_EXPIRED',
        message: expect.any(String),
      }),
    }));
  });

  test('should reject with 503 when Redis throws an unexpected error', async () => {
    const payload = Buffer.from(JSON.stringify({
      sub: '123e4567-e89b-12d3-a456-426614174000',
      jti: 'token-jti-123',
    })).toString('base64url');
    req.headers.authorization = `Bearer header.${payload}.signature`;

    mockRedis.get.mockRejectedValue(new Error('Connection reset by peer'));

    await tokenBlacklist(req, res, next);
    expect(next).not.toHaveBeenCalled();
    expect(res.status).toHaveBeenCalledWith(503);
    expect(res.json).toHaveBeenCalledWith(expect.objectContaining({
      error: expect.objectContaining({
        code: 'TOKEN_STATUS_UNAVAILABLE',
      }),
    }));
  });

  test('should bypass blacklist checks for public webhook endpoints even if Authorization header exists', async () => {
    const payload = Buffer.from(JSON.stringify({
      sub: 'locked-user-uuid',
      jti: 'revoked-token-jti',
    })).toString('base64url');
    req.originalUrl = '/api/v1/webhooks/momo';
    req.headers.authorization = `Bearer header.${payload}.signature`;

    await tokenBlacklist(req, res, next);
    expect(next).toHaveBeenCalledTimes(1);
    expect(res.status).not.toHaveBeenCalled();
    expect(mockRedis.get).not.toHaveBeenCalled();
  });
});
