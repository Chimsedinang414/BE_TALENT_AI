/**
 * @file auth.js
 * @description Authentication helper for k6 performance tests.
 *
 * Provides getAuthToken() which performs a POST /api/v1/auth/login and
 * returns the accessToken. A module-level cache per email prevents repeated login
 * calls within a single VU's lifetime.
 * Also provides ensureUserAndGetToken() to auto-register test users if they do not exist.
 *
 * Usage:
 *   import { getAuthToken, ensureUserAndGetToken, getBearerHeaders } from '../helpers/auth.js';
 */

import http from 'k6/http';
import { check } from 'k6';

// ---------------------------------------------------------------------------
// Module-level token cache mapped by email (per VU)
// ---------------------------------------------------------------------------
const _tokenCache = {};

/**
 * Login and return a valid accessToken.
 * The token is cached for TTL ms to avoid hammering the auth endpoint on every iteration.
 *
 * @param {string} baseUrl   - Base URL of the API Gateway (e.g. http://localhost:3000)
 * @param {string} email     - Login email
 * @param {string} password  - Login password
 * @param {number} [ttlMs]   - How long (ms) to cache the token. Default: 55 minutes.
 * @returns {string|null}    - Valid JWT accessToken or null
 */
export function getAuthToken(baseUrl, email, password, ttlMs = 55 * 60 * 1000) {
  const now = Date.now();
  const cacheKey = email.toLowerCase().trim();

  // Return cached token if still valid
  if (_tokenCache[cacheKey] && _tokenCache[cacheKey].token && now < _tokenCache[cacheKey].expiresAt) {
    return _tokenCache[cacheKey].token;
  }

  const loginUrl = `${baseUrl}/api/v1/auth/login`;
  const payload = JSON.stringify({ email, password });
  const params = {
    headers: {
      'Content-Type': 'application/json',
      'Accept': 'application/json',
    },
    timeout: '15s',
    tags: { name: 'auth-login' },
  };

  const res = http.post(loginUrl, payload, params);

  const success = check(res, {
    '[auth] login status is 200': (r) => r.status === 200,
    '[auth] response has accessToken': (r) => {
      try {
        const body = JSON.parse(r.body);
        return (
          body &&
          body.data &&
          typeof body.data.accessToken === 'string' &&
          body.data.accessToken.length > 0
        );
      } catch (_) {
        return false;
      }
    },
  });

  if (!success) {
    return null;
  }

  try {
    const body = JSON.parse(res.body);
    const token = body.data.accessToken;
    _tokenCache[cacheKey] = {
      token,
      expiresAt: now + ttlMs,
    };
    return token;
  } catch (e) {
    return null;
  }
}

/**
 * Ensures a user account exists by registering if login fails, then returns an access token.
 * Highly recommended for fresh VPS Staging environments where test accounts are not pre-seeded.
 *
 * @param {string} baseUrl
 * @param {string} email
 * @param {string} password
 * @param {string} [displayName]
 * @param {'CANDIDATE'|'RECRUITER'} [role]
 * @returns {string|null}
 */
export function ensureUserAndGetToken(baseUrl, email, password, displayName, role = 'CANDIDATE') {
  let token = getAuthToken(baseUrl, email, password);
  if (token) {
    return token;
  }

  // Attempt registration if login failed
  const registerUrl = `${baseUrl}/api/v1/auth/register`;
  const regPayload = JSON.stringify({
    email,
    password,
    displayName: displayName || email.split('@')[0],
    role: role.toUpperCase(),
  });

  const regParams = {
    headers: {
      'Content-Type': 'application/json',
      'Accept': 'application/json',
    },
    timeout: '15s',
    tags: { name: 'auth-register' },
  };

  const regRes = http.post(registerUrl, regPayload, regParams);

  if (regRes.status === 201) {
    try {
      const regBody = JSON.parse(regRes.body);
      if (regBody && regBody.data && regBody.data.accessToken) {
        const cacheKey = email.toLowerCase().trim();
        _tokenCache[cacheKey] = {
          token: regBody.data.accessToken,
          expiresAt: Date.now() + 55 * 60 * 1000,
        };
        return regBody.data.accessToken;
      }
    } catch (_) {}
  }

  // Retry login after registration
  return getAuthToken(baseUrl, email, password);
}

/**
 * Build HTTP headers object with Bearer authorization.
 *
 * @param {string} token - JWT access token
 * @returns {Object}     - Headers object ready to pass as params.headers
 */
export function getBearerHeaders(token) {
  return {
    'Content-Type': 'application/json',
    'Accept': 'application/json',
    Authorization: `Bearer ${token}`,
    'X-Test-Source': 'k6-performance-test',
  };
}

/**
 * Invalidate cached tokens.
 */
export function clearTokenCache(email) {
  if (email) {
    delete _tokenCache[email.toLowerCase().trim()];
  } else {
    for (const k of Object.keys(_tokenCache)) {
      delete _tokenCache[k];
    }
  }
}
