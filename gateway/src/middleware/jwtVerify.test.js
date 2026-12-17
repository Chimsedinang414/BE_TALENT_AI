'use strict';

const crypto = require('crypto');
const jwtVerify = require('./jwtVerify');
const { deriveKeyBytes } = jwtVerify;

function signTestJwt(payload, secret, alg = 'HS256') {
  const header = Buffer.from(JSON.stringify({ alg, typ: 'JWT' })).toString('base64url');
  const body = Buffer.from(JSON.stringify(payload)).toString('base64url');
  const hashAlg = alg === 'HS512' ? 'sha512' : alg === 'HS384' ? 'sha384' : 'sha256';
  const sig = crypto
    .createHmac(hashAlg, deriveKeyBytes(secret))
    .update(`${header}.${body}`)
    .digest('base64url');
  return `${header}.${body}.${sig}`;
}

describe('jwtVerify middleware', () => {
  const originalSecret = process.env.JWT_SECRET;
  let req;
  let res;
  let next;

  beforeEach(() => {
    process.env.JWT_SECRET = 'super-secret-jwt-key-for-testing-123456';
    req = {
      originalUrl: '/api/v1/jobs',
      headers: {},
    };
    res = {
      status: jest.fn().mockReturnThis(),
      json: jest.fn().mockReturnThis(),
    };
    next = jest.fn();
  });

  afterEach(() => {
    if (originalSecret === undefined) delete process.env.JWT_SECRET;
    else process.env.JWT_SECRET = originalSecret;
  });

  test('passes through when Authorization header is absent', () => {
    jwtVerify(req, res, next);
    expect(next).toHaveBeenCalledTimes(1);
    expect(res.status).not.toHaveBeenCalled();
  });

  test('passes through for webhook endpoints even with invalid token', () => {
    req.originalUrl = '/api/v1/webhooks/vnpay';
    req.headers.authorization = 'Bearer tampered.token.sig';
    jwtVerify(req, res, next);
    expect(next).toHaveBeenCalledTimes(1);
    expect(res.status).not.toHaveBeenCalled();
  });

  test('verifies valid HS256 token with UTF-8 secret and attaches jwtPayload', () => {
    const token = signTestJwt(
      { sub: 'user-123', jti: 'jti-1', exp: Math.floor(Date.now() / 1000) + 300 },
      process.env.JWT_SECRET,
    );
    req.headers.authorization = `Bearer ${token}`;

    jwtVerify(req, res, next);
    expect(next).toHaveBeenCalledTimes(1);
    expect(req.jwtPayload).toEqual(expect.objectContaining({ sub: 'user-123', jti: 'jti-1' }));
  });

  test('verifies valid token with Base64-encoded >=32-byte secret', () => {
    const base64Secret = crypto.randomBytes(32).toString('base64');
    process.env.JWT_SECRET = base64Secret;
    const token = signTestJwt(
      { sub: 'user-b64', exp: Math.floor(Date.now() / 1000) + 300 },
      base64Secret,
    );
    req.headers.authorization = `Bearer ${token}`;

    jwtVerify(req, res, next);
    expect(next).toHaveBeenCalledTimes(1);
    expect(req.jwtPayload.sub).toBe('user-b64');
  });

  test('rejects token with tampered signature (401 SESSION_EXPIRED)', () => {
    const token = signTestJwt(
      { sub: 'user-123', exp: Math.floor(Date.now() / 1000) + 300 },
      'different-secret-key-99999999999999999',
    );
    req.headers.authorization = `Bearer ${token}`;

    jwtVerify(req, res, next);
    expect(next).not.toHaveBeenCalled();
    expect(res.status).toHaveBeenCalledWith(401);
    expect(res.json).toHaveBeenCalledWith(expect.objectContaining({
      error: expect.objectContaining({ code: 'SESSION_EXPIRED' }),
    }));
  });

  test('rejects expired token (401 SESSION_EXPIRED)', () => {
    const token = signTestJwt(
      { sub: 'user-123', exp: Math.floor(Date.now() / 1000) - 10 },
      process.env.JWT_SECRET,
    );
    req.headers.authorization = `Bearer ${token}`;

    jwtVerify(req, res, next);
    expect(next).not.toHaveBeenCalled();
    expect(res.status).toHaveBeenCalledWith(401);
    expect(res.json).toHaveBeenCalledWith(expect.objectContaining({
      error: expect.objectContaining({ code: 'SESSION_EXPIRED' }),
    }));
  });

  test('caches derived HMAC key bytes for unchanged secret and refreshes when secret changes (G3)', () => {
    const secretA = 'cache-secret-a-0123456789abcdef0123456789';
    const secretB = 'cache-secret-b-0123456789abcdef0123456789';
    const first = deriveKeyBytes(secretA);
    const second = deriveKeyBytes(secretA);
    const third = deriveKeyBytes(secretB);

    expect(second).toBe(first);
    expect(third).not.toBe(first);
    expect(third.equals(first)).toBe(false);
  });
});
