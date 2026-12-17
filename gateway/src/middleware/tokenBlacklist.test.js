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

  test('should fail-closed with 503 on admin routes when Redis throws an unexpected error', async () => {
    const payload = Buffer.from(JSON.stringify({
      sub: '123e4567-e89b-12d3-a456-426614174000',
      jti: 'token-jti-123',
    })).toString('base64url');
    req.originalUrl = '/api/v1/admin/users';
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

  test('should fail-closed with 503 on non-admin routes when Redis client is unavailable', async () => {
    const payload = Buffer.from(JSON.stringify({
      sub: '123e4567-e89b-12d3-a456-426614174000',
      jti: 'token-jti-123',
    })).toString('base64url');
    req.originalUrl = '/api/v1/jobs';
    req.headers.authorization = `Bearer header.${payload}.signature`;
    setRedisClient(null);

    await tokenBlacklist(req, res, next);
    expect(next).not.toHaveBeenCalled();
    expect(res.status).toHaveBeenCalledWith(503);
    expect(res.json).toHaveBeenCalledWith(expect.objectContaining({
      error: expect.objectContaining({
        code: 'TOKEN_STATUS_UNAVAILABLE',
      }),
    }));
  });

  test('should fail-closed with 503 on non-admin routes when Redis throws an unexpected error', async () => {
    const payload = Buffer.from(JSON.stringify({
      sub: '123e4567-e89b-12d3-a456-426614174000',
      jti: 'token-jti-123',
    })).toString('base64url');
    req.originalUrl = '/api/v1/jobs';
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

  test('should reject with 401 TOKEN_REVOKED when iat <= revoked:user:<id> and allow newer tokens', async () => {
    const userId = '123e4567-e89b-12d3-a456-426614174000';
    mockRedis.get.mockImplementation(async (key) => {
      if (key === `revoked:user:${userId}`) return '1700000100';
      return null;
    });

    const oldPayload = Buffer.from(JSON.stringify({ sub: userId, iat: 1700000100 })).toString('base64url');
    req.headers.authorization = `Bearer header.${oldPayload}.signature`;
    await tokenBlacklist(req, res, next);
    expect(next).not.toHaveBeenCalled();
    expect(res.status).toHaveBeenCalledWith(401);
    expect(res.json).toHaveBeenCalledWith(expect.objectContaining({
      error: expect.objectContaining({ code: 'TOKEN_REVOKED' }),
    }));

    jest.clearAllMocks();
    const newPayload = Buffer.from(JSON.stringify({ sub: userId, iat: 1700000101 })).toString('base64url');
    req.headers.authorization = `Bearer header.${newPayload}.signature`;
    await tokenBlacklist(req, res, next);
    expect(next).toHaveBeenCalledTimes(1);
    expect(res.status).not.toHaveBeenCalled();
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

  describe('MGET batching (G2) and req.jwtPayload reuse (G3)', () => {
    let mgetRedis;

    beforeEach(() => {
      mgetRedis = {
        mGet: jest.fn().mockResolvedValue([null, null, null]),
        get: jest.fn().mockResolvedValue(null),
      };
      setRedisClient(mgetRedis);
    });

    test('checks token, revocation epoch, and user blacklist in a single MGET call when valid', async () => {
      req.jwtPayload = { sub: 'user-mget-1', jti: 'jti-mget-1', iat: 1700000200 };
      req.headers.authorization = 'Bearer ignored.not-decoded.when-verified';

      await tokenBlacklist(req, res, next);
      expect(next).toHaveBeenCalledTimes(1);
      expect(res.status).not.toHaveBeenCalled();
      expect(mgetRedis.mGet).toHaveBeenCalledTimes(1);
      expect(mgetRedis.mGet).toHaveBeenCalledWith([
        'blacklist:token:jti-mget-1',
        'revoked:user:user-mget-1',
        'blacklist:user:user-mget-1',
      ]);
      expect(mgetRedis.get).not.toHaveBeenCalled();
    });

    test('rejects with 401 SESSION_EXPIRED when token JTI is blacklisted via MGET', async () => {
      req.jwtPayload = { sub: 'user-mget-2', jti: 'jti-revoked', iat: 1700000200 };
      req.headers.authorization = 'Bearer h.p.s';
      mgetRedis.mGet.mockResolvedValue(['revoked', null, null]);

      await tokenBlacklist(req, res, next);
      expect(next).not.toHaveBeenCalled();
      expect(mgetRedis.mGet).toHaveBeenCalledTimes(1);
      expect(res.status).toHaveBeenCalledWith(401);
      expect(res.json).toHaveBeenCalledWith(expect.objectContaining({
        error: expect.objectContaining({ code: 'SESSION_EXPIRED' }),
      }));
    });

    test('rejects with 401 SESSION_EXPIRED when account is locked via MGET', async () => {
      req.jwtPayload = { sub: 'user-locked', jti: 'jti-ok', iat: 1700000200 };
      req.headers.authorization = 'Bearer h.p.s';
      mgetRedis.mGet.mockResolvedValue([null, null, 'locked']);

      await tokenBlacklist(req, res, next);
      expect(next).not.toHaveBeenCalled();
      expect(mgetRedis.mGet).toHaveBeenCalledTimes(1);
      expect(res.status).toHaveBeenCalledWith(401);
      expect(res.json).toHaveBeenCalledWith(expect.objectContaining({
        error: expect.objectContaining({ code: 'SESSION_EXPIRED' }),
      }));
    });

    test('fails closed with 503 TOKEN_STATUS_UNAVAILABLE when MGET throws or returns invalid shape', async () => {
      req.jwtPayload = { sub: 'user-mget-3', jti: 'jti-3', iat: 1700000200 };
      req.headers.authorization = 'Bearer h.p.s';
      mgetRedis.mGet.mockRejectedValueOnce(new Error('ETIMEDOUT'));

      await tokenBlacklist(req, res, next);
      expect(next).not.toHaveBeenCalled();
      expect(res.status).toHaveBeenCalledWith(503);
      expect(res.json).toHaveBeenCalledWith(expect.objectContaining({
        error: expect.objectContaining({ code: 'TOKEN_STATUS_UNAVAILABLE' }),
      }));

      jest.clearAllMocks();
      mgetRedis.mGet.mockResolvedValueOnce([null]); // unexpected shorter array
      await tokenBlacklist(req, res, next);
      expect(next).not.toHaveBeenCalled();
      expect(res.status).toHaveBeenCalledWith(503);
    });

    test('falls back to sequential GET when GATEWAY_BLACKLIST_MGET_ENABLED=false (G2 rollback)', async () => {
      const prev = process.env.GATEWAY_BLACKLIST_MGET_ENABLED;
      process.env.GATEWAY_BLACKLIST_MGET_ENABLED = 'false';
      try {
        req.jwtPayload = { sub: 'user-rb', jti: 'jti-rb', iat: 1700000200 };
        req.headers.authorization = 'Bearer h.p.s';
        await tokenBlacklist(req, res, next);

        expect(next).toHaveBeenCalledTimes(1);
        expect(mgetRedis.mGet).not.toHaveBeenCalled();
        expect(mgetRedis.get).toHaveBeenCalledTimes(3);
      } finally {
        if (prev === undefined) delete process.env.GATEWAY_BLACKLIST_MGET_ENABLED;
        else process.env.GATEWAY_BLACKLIST_MGET_ENABLED = prev;
      }
    });
  });
});
