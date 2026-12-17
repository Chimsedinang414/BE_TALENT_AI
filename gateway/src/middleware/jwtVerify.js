'use strict';

const crypto = require('crypto');

const ALG_MAP = {
  HS256: 'sha256',
  HS384: 'sha384',
  HS512: 'sha512',
};

let cachedSecret = null;
let cachedKeyBytes = null;

/**
 * Derive HMAC key bytes matching auth-service JwtTokenProvider:
 * try Base64 decode (>= 32 bytes), otherwise raw UTF-8, zero-padded to 32 bytes if shorter.
 * Caches the derived Buffer for the active secret to avoid repeated Base64 allocations per request.
 *
 * @param {string} secret
 * @returns {Buffer}
 */
function deriveKeyBytes(secret) {
  if (secret === cachedSecret && cachedKeyBytes) {
    return cachedKeyBytes;
  }

  let keyBytes;
  try {
    const decoded = Buffer.from(secret, 'base64');
    const normalized = secret.replace(/=+$/, '');
    const reencoded = decoded.toString('base64').replace(/=+$/, '');
    if (decoded.length >= 32 && normalized === reencoded) {
      keyBytes = decoded;
    } else {
      keyBytes = Buffer.from(secret, 'utf8');
    }
  } catch {
    keyBytes = Buffer.from(secret, 'utf8');
  }

  if (keyBytes.length < 32) {
    const padded = Buffer.alloc(32);
    keyBytes.copy(padded);
    keyBytes = padded;
  }

  cachedSecret = secret;
  cachedKeyBytes = keyBytes;
  return keyBytes;
}

/**
 * Verify a JWT compact string using HMAC-SHA and validate exp/nbf claims.
 *
 * @param {string} token
 * @param {string} secret
 * @returns {{ valid: boolean, reason?: string, payload?: object }}
 */
function verifyJwt(token, secret) {
  const parts = token.split('.');
  if (parts.length !== 3) {
    return { valid: false, reason: 'MALFORMED_TOKEN' };
  }

  const [headerB64, payloadB64, signatureB64] = parts;
  let header;
  let payload;
  try {
    header = JSON.parse(Buffer.from(headerB64, 'base64url').toString('utf8'));
    payload = JSON.parse(Buffer.from(payloadB64, 'base64url').toString('utf8'));
  } catch {
    return { valid: false, reason: 'MALFORMED_TOKEN' };
  }

  const hashAlg = ALG_MAP[header && header.alg];
  if (!hashAlg) {
    return { valid: false, reason: 'UNSUPPORTED_ALG' };
  }

  const keyBytes = deriveKeyBytes(secret);
  const expectedSig = crypto
    .createHmac(hashAlg, keyBytes)
    .update(`${headerB64}.${payloadB64}`)
    .digest();

  let actualSig;
  try {
    actualSig = Buffer.from(signatureB64, 'base64url');
  } catch {
    return { valid: false, reason: 'INVALID_SIGNATURE' };
  }

  if (
    actualSig.length !== expectedSig.length ||
    !crypto.timingSafeEqual(actualSig, expectedSig)
  ) {
    return { valid: false, reason: 'INVALID_SIGNATURE' };
  }

  const nowSec = Math.floor(Date.now() / 1000);
  if (typeof payload.exp === 'number' && payload.exp <= nowSec) {
    return { valid: false, reason: 'TOKEN_EXPIRED' };
  }
  if (typeof payload.nbf === 'number' && payload.nbf > nowSec) {
    return { valid: false, reason: 'TOKEN_NOT_ACTIVE' };
  }

  return { valid: true, payload };
}

/**
 * Express middleware: verify Bearer JWT signature & expiration at Gateway edge
 * when JWT_SECRET is configured.
 */
function jwtVerify(req, res, next) {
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

  const secret = process.env.JWT_SECRET;
  if (!secret) {
    return next();
  }

  const result = verifyJwt(token, secret);
  if (!result.valid) {
    return res.status(401).json({
      error: {
        code: 'SESSION_EXPIRED',
        message: 'Phiên đăng nhập không hợp lệ hoặc đã hết hạn',
        timestamp: new Date().toISOString(),
      },
    });
  }

  req.jwtPayload = result.payload;
  return next();
}

module.exports = jwtVerify;
module.exports.verifyJwt = verifyJwt;
module.exports.deriveKeyBytes = deriveKeyBytes;
