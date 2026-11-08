/**
 * @file auth.js
 * @description Authentication helper for k6 performance tests.
 *
 * Provides getAuthToken() which performs a POST /api/v1/auth/login and
 * returns the accessToken. A module-level cache prevents repeated login
 * calls within a single VU's lifetime (the shared object is per-VU in k6).
 *
 * Usage:
 *   import { getAuthToken, getBearerHeaders } from '../helpers/auth.js';
 *
 *   export default function () {
 *     const token = getAuthToken(BASE_URL, AUTH_EMAIL, AUTH_PASSWORD);
 *     const headers = getBearerHeaders(token);
 *     http.get(`${BASE_URL}/api/v1/me`, { headers });
 *   }
 */

import http from 'k6/http';
import { check } from 'k6';

// ---------------------------------------------------------------------------
// Module-level token cache (per VU — k6 runs each VU in its own JS context)
// ---------------------------------------------------------------------------
const _tokenCache = {
  token: null,
  expiresAt: 0, // epoch ms
};

/**
 * Login and return a valid accessToken.
 * The token is cached for TOKEN_TTL_MS milliseconds to avoid hammering
 * the auth endpoint on every iteration.
 *
 * @param {string} baseUrl   - Base URL of the API Gateway (e.g. http://localhost:3000)
 * @param {string} email     - Login email
 * @param {string} password  - Login password
 * @param {number} [ttlMs]   - How long (ms) to cache the token. Default: 55 minutes.
 * @returns {string}         - Valid JWT accessToken
 */
export function getAuthToken(baseUrl, email, password, ttlMs = 55 * 60 * 1000) {
  const now = Date.now();

  // Return cached token if still valid
  if (_tokenCache.token && now < _tokenCache.expiresAt) {
    return _tokenCache.token;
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
    console.error(
      `[auth] Login failed for ${email}. Status: ${res.status}, Body: ${res.body}`
    );
    // Return null — callers must handle missing token gracefully
    return null;
  }

  let body;
  try {
    body = JSON.parse(res.body);
  } catch (e) {
    console.error(`[auth] Failed to parse login response: ${e.message}`);
    return null;
  }

  const token = body.data.accessToken;

  // Update cache
  _tokenCache.token = token;
  _tokenCache.expiresAt = now + ttlMs;

  return token;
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
 * Invalidate the cached token (useful for testing re-authentication behavior).
 */
export function clearTokenCache() {
  _tokenCache.token = null;
  _tokenCache.expiresAt = 0;
}

/**
 * Check if a cached token is currently available and not expired.
 * @returns {boolean}
 */
export function hasValidCachedToken() {
  return Boolean(_tokenCache.token) && Date.now() < _tokenCache.expiresAt;
}
