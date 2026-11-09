/**
 * @file auth.js
 * @description Authentication helper for k6 performance tests.
 *
 * Provides getAuthToken() and ensureUserAndGetToken() to authenticate
 * candidates and recruiters against TalentAI Gateway / Auth Service.
 * Robustly parses JWT tokens across all response formats:
 *   - data.tokens.accessToken (TalentAI Spring Boot standard)
 *   - data.accessToken (flat DTO standard)
 *   - tokens.accessToken / accessToken (fallback)
 *
 * Usage:
 *   import { getAuthToken, ensureUserAndGetToken, getBearerHeaders } from '../helpers/auth.js';
 */

import http from 'k6/http';
import { check } from 'k6';

// Module-level token cache mapped by email (per VU)
const _tokenCache = {};

/**
 * Robustly extracts the JWT access token from various Spring Boot JSON response wrappers.
 *
 * @param {Object} body - Parsed JSON response body
 * @returns {string|null}
 */
export function extractAccessToken(body) {
  if (!body) return null;

  // 1. Chuẩn TalentAI Spring Boot AuthResponse:
  // { success: true, data: { user: {...}, tokens: { accessToken: "...", ... } } }
  if (body.data && body.data.tokens && typeof body.data.tokens.accessToken === 'string') {
    return body.data.tokens.accessToken;
  }
  if (body.data && body.data.tokens && typeof body.data.tokens.access_token === 'string') {
    return body.data.tokens.access_token;
  }

  // 2. Chuẩn flat DTO: { success: true, data: { accessToken: "..." } }
  if (body.data && typeof body.data.accessToken === 'string') {
    return body.data.accessToken;
  }
  if (body.data && typeof body.data.access_token === 'string') {
    return body.data.access_token;
  }

  // 3. Fallback direct tokens / token
  if (body.tokens && typeof body.tokens.accessToken === 'string') {
    return body.tokens.accessToken;
  }
  if (typeof body.accessToken === 'string') {
    return body.accessToken;
  }
  if (typeof body.access_token === 'string') {
    return body.access_token;
  }
  if (body.data && typeof body.data.token === 'string') {
    return body.data.token;
  }
  if (typeof body.token === 'string') {
    return body.token;
  }

  return null;
}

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
  const cacheKey = (email || '').toLowerCase().trim();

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
      'X-Test-Source': 'k6-performance-test',
    },
    timeout: '20s',
    tags: { name: 'auth-login' },
  };

  const res = http.post(loginUrl, payload, params);

  let token = null;
  if (res.status === 200) {
    try {
      const body = JSON.parse(res.body);
      token = extractAccessToken(body);
    } catch (_) {}
  }

  const loginOk = check(res, {
    '[auth] login status is 200': (r) => r.status === 200,
    '[auth] accessToken acquired': () => token !== null && token.length > 0,
  });

  if (loginOk && token) {
    _tokenCache[cacheKey] = {
      token,
      expiresAt: now + ttlMs,
    };
    return token;
  }

  return null;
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
  const cacheKey = (email || '').toLowerCase().trim();
  if (_tokenCache[cacheKey] && _tokenCache[cacheKey].token && Date.now() < _tokenCache[cacheKey].expiresAt) {
    return _tokenCache[cacheKey].token;
  }

  // Attempt login first
  let token = getAuthToken(baseUrl, email, password);
  if (token) {
    return token;
  }

  // If login failed (e.g. 401 / user does not exist), attempt registration
  const registerUrl = `${baseUrl}/api/v1/auth/register`;
  const regPayload = JSON.stringify({
    email,
    password,
    displayName: displayName || email.split('@')[0],
    role: (role || 'CANDIDATE').toUpperCase(),
  });

  const regParams = {
    headers: {
      'Content-Type': 'application/json',
      'Accept': 'application/json',
      'X-Test-Source': 'k6-performance-test',
    },
    timeout: '25s',
    tags: { name: 'auth-register' },
  };

  const regRes = http.post(registerUrl, regPayload, regParams);

  if (regRes.status === 201) {
    try {
      const regBody = JSON.parse(regRes.body);
      token = extractAccessToken(regBody);
      if (token) {
        _tokenCache[cacheKey] = {
          token,
          expiresAt: Date.now() + 55 * 60 * 1000,
        };
        return token;
      }
    } catch (_) {}
  }

  // If registration succeeded or email already existed, retry login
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
