'use strict';

const crypto = require('crypto');
const express = require('express');
const rateLimit = require('express-rate-limit');

const COOKIE_NAME = 'talentai_docs_session';
const DEFAULT_SESSION_TTL_MS = 12 * 60 * 60 * 1000;
const LOGIN_PATH = '/docs/login';
const LOGOUT_PATH = '/docs/logout';
const AUTH_REQUEST_TIMEOUT_MS = 10000;

/**
 * Determine whether Swagger authentication gate should be enforced.
 */
function isSwaggerAuthEnabled(options = {}) {
  if (typeof options.authEnabled === 'boolean') {
    return options.authEnabled;
  }
  const flag = (process.env.SWAGGER_AUTH_ENABLED || '').trim().toLowerCase();
  if (flag === 'true') return true;
  if (flag === 'false') return false;

  const allowedEmails = (options.allowedEmails ?? process.env.SWAGGER_ALLOWED_EMAILS ?? '').trim();
  return process.env.NODE_ENV === 'production' || Boolean(allowedEmails);
}

/**
 * Parse comma-separated email whitelist into a normalized Set.
 */
function parseAllowedEmails(raw) {
  if (!raw || typeof raw !== 'string') {
    return new Set();
  }
  return new Set(
    raw
      .split(',')
      .map((email) => email.trim().toLowerCase())
      .filter(Boolean)
  );
}

/**
 * Derive a domain-separated 32-byte HMAC signing key for Swagger cookies.
 */
function resolveSigningKey(explicitSecret) {
  const candidates = [
    explicitSecret,
    process.env.SWAGGER_SESSION_SECRET,
    process.env.JWT_SECRET,
  ];
  const baseSecret = candidates
    .map((value) => (typeof value === 'string' ? value.trim() : ''))
    .find(Boolean) || '';

  if (!baseSecret) {
    console.warn(JSON.stringify({
      level: 'warn',
      message: 'SWAGGER_SESSION_SECRET and JWT_SECRET are unset; using ephemeral Swagger session key',
      timestamp: new Date().toISOString(),
    }));
    return crypto.randomBytes(32);
  }

  return crypto
    .createHmac('sha256', 'talentai-swagger-docs-session-v1')
    .update(baseSecret)
    .digest();
}

/**
 * Check whether user is ADMIN or in the allowed email list.
 */
function isAuthorizedUser(email, roles, allowedEmails) {
  const normalizedRoles = Array.isArray(roles)
    ? roles.map((role) => String(role || '').trim().toUpperCase())
    : [];
  const isAdmin = normalizedRoles.includes('ADMIN') || normalizedRoles.includes('ROLE_ADMIN');
  if (isAdmin) {
    return true;
  }

  const normalizedEmail = String(email || '').trim().toLowerCase();
  return Boolean(normalizedEmail) && allowedEmails.has(normalizedEmail);
}

/**
 * Parse HTTP Cookie header into key-value pairs safely.
 */
function parseCookies(cookieHeader) {
  const cookies = {};
  if (!cookieHeader || typeof cookieHeader !== 'string') {
    return cookies;
  }
  for (const part of cookieHeader.split(';')) {
    const separator = part.indexOf('=');
    if (separator <= 0) continue;
    const name = part.slice(0, separator).trim();
    const rawValue = part.slice(separator + 1).trim();
    try {
      cookies[name] = decodeURIComponent(rawValue);
    } catch {
      cookies[name] = rawValue;
    }
  }
  return cookies;
}

/**
 * Create an HMAC-SHA256 signed token for the Swagger session cookie.
 */
function signSession(payload, signingKey) {
  const encoded = Buffer.from(JSON.stringify(payload), 'utf8').toString('base64url');
  const signature = crypto.createHmac('sha256', signingKey).update(encoded).digest('base64url');
  return `${encoded}.${signature}`;
}

/**
 * Verify session token signature, expiry, and current allowlist/admin permission.
 */
function verifySession(token, signingKey, allowedEmails) {
  if (!token || typeof token !== 'string') {
    return null;
  }
  const dotIndex = token.indexOf('.');
  if (dotIndex <= 0 || dotIndex === token.length - 1) {
    return null;
  }
  const encoded = token.slice(0, dotIndex);
  const signature = token.slice(dotIndex + 1);
  const expectedSig = crypto.createHmac('sha256', signingKey).update(encoded).digest('base64url');

  const sigBuffer = Buffer.from(signature, 'utf8');
  const expectedBuffer = Buffer.from(expectedSig, 'utf8');
  if (sigBuffer.length !== expectedBuffer.length || !crypto.timingSafeEqual(sigBuffer, expectedBuffer)) {
    return null;
  }

  try {
    const data = JSON.parse(Buffer.from(encoded, 'base64url').toString('utf8'));
    if (!data || typeof data.exp !== 'number' || data.exp <= Date.now()) {
      return null;
    }
    if (!isAuthorizedUser(data.email, data.roles, allowedEmails)) {
      return null;
    }
    return data;
  } catch {
    return null;
  }
}

function isHttpsRequest(req) {
  if (req.secure) return true;
  const forwardedProto = String(req.get('x-forwarded-proto') || '').split(',')[0].trim().toLowerCase();
  return forwardedProto === 'https';
}

function buildCookieHeader({ value, maxAgeSeconds, secure }) {
  const parts = [
    `${COOKIE_NAME}=${encodeURIComponent(value)}`,
    'Path=/docs',
    'HttpOnly',
    'SameSite=Lax',
    `Max-Age=${maxAgeSeconds}`,
  ];
  if (secure) {
    parts.push('Secure');
  }
  return parts.join('; ');
}

function escapeHtml(value) {
  return String(value || '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

function renderLoginPage({ errorMessage = '', email = '' } = {}) {
  const errorBlock = errorMessage
    ? `<div class="error" role="alert">${escapeHtml(errorMessage)}</div>`
    : '';
  return `<!doctype html>
<html lang="vi">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>TalentAI API Docs — Đăng nhập</title>
  <style>
    * { box-sizing: border-box; }
    body {
      margin: 0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
      background: #0f172a; color: #e2e8f0; display: flex; min-height: 100vh;
      align-items: center; justify-content: center; padding: 20px;
    }
    .card {
      width: 100%; max-width: 400px; background: #1e293b; border: 1px solid #334155;
      border-radius: 12px; padding: 28px; box-shadow: 0 20px 45px rgba(0,0,0,0.4);
    }
    h1 { margin: 0 0 8px; font-size: 20px; color: #f8fafc; }
    p { margin: 0 0 20px; font-size: 13px; color: #94a3b8; line-height: 1.5; }
    label { display: block; font-size: 13px; font-weight: 600; margin-bottom: 6px; color: #cbd5e1; }
    input {
      width: 100%; padding: 10px 12px; border-radius: 8px; border: 1px solid #475569;
      background: #0f172a; color: #f8fafc; font-size: 14px; margin-bottom: 14px;
    }
    input:focus { outline: none; border-color: #38bdf8; }
    button {
      width: 100%; padding: 11px; border: 0; border-radius: 8px; cursor: pointer;
      background: #0284c7; color: #fff; font-size: 14px; font-weight: 600;
    }
    button:hover { background: #0369a1; }
    .error {
      background: rgba(239,68,68,0.15); border: 1px solid #ef4444; color: #fecaca;
      padding: 10px 12px; border-radius: 8px; font-size: 13px; margin-bottom: 16px;
    }
  </style>
</head>
<body>
  <main class="card">
    <h1>TalentAI Swagger Docs</h1>
    <p>Chỉ tài khoản <strong>ADMIN</strong> hoặc email trong danh sách được cấp phép mới có thể truy cập tài liệu API.</p>
    ${errorBlock}
    <form method="POST" action="${LOGIN_PATH}">
      <label for="email">Email tài khoản</label>
      <input id="email" name="email" type="email" required autocomplete="email" value="${escapeHtml(email)}" placeholder="dev@talentai.me">
      <label for="password">Mật khẩu</label>
      <input id="password" name="password" type="password" required autocomplete="current-password" placeholder="••••••••">
      <button type="submit">Đăng nhập xem Swagger</button>
    </form>
  </main>
</body>
</html>`;
}

function shouldReturnJsonUnauthorized(req) {
  const requestPath = `${req.baseUrl || ''}${req.path || ''}`;
  if (requestPath.startsWith('/docs/openapi/') || requestPath === '/docs/initializer.js') {
    return true;
  }
  const accept = String(req.get('accept') || '').toLowerCase();
  return accept.includes('application/json') && !accept.includes('text/html');
}

/**
 * Mount login/logout routes and session cookie verification middleware onto docs router.
 */
function attachSwaggerAuth(router, upstreams, options = {}) {
  const allowedEmails = parseAllowedEmails(options.allowedEmails ?? process.env.SWAGGER_ALLOWED_EMAILS);
  const signingKey = resolveSigningKey(options.sessionSecret);
  const rawTtl = options.sessionTtlMs ?? (process.env.SWAGGER_SESSION_TTL_MS || undefined);
  const parsedTtl = Number(rawTtl);
  const sessionTtlMs = Number.isFinite(parsedTtl) && parsedTtl > 0 ? parsedTtl : DEFAULT_SESSION_TTL_MS;
  const authBaseUrl = String(upstreams.auth || '').replace(/\/$/, '');

  const loginLimiter = rateLimit({
    windowMs: 5 * 60 * 1000,
    max: Number(options.loginMaxAttempts || 20),
    standardHeaders: true,
    legacyHeaders: false,
    validate: { xForwardedForHeader: false, trustProxy: false },
    handler: (req, res) => {
      res.status(429).type('html').send(renderLoginPage({
        errorMessage: 'Thử đăng nhập quá nhiều lần, vui lòng đợi vài phút.',
      }));
    },
  });

  const readValidSession = (req) => {
    const cookies = parseCookies(req.headers.cookie);
    return verifySession(cookies[COOKIE_NAME], signingKey, allowedEmails);
  };

  router.get(LOGIN_PATH, (req, res) => {
    if (readValidSession(req)) {
      return res.redirect('/docs/');
    }
    return res.status(200).type('html').send(renderLoginPage());
  });

  router.post(
    LOGIN_PATH,
    loginLimiter,
    express.urlencoded({ extended: false }),
    express.json(),
    async (req, res) => {
      const email = String(req.body?.email || '').trim();
      const password = String(req.body?.password || '');
      if (!email || !password) {
        return res.status(400).type('html').send(renderLoginPage({
          email,
          errorMessage: 'Vui lòng nhập đầy đủ email và mật khẩu.',
        }));
      }

      if (!authBaseUrl) {
        return res.status(503).type('html').send(renderLoginPage({
          email,
          errorMessage: 'Không tìm thấy cấu hình auth-service để xác thực.',
        }));
      }

      let loginResponse;
      let payload;
      try {
        loginResponse = await fetch(`${authBaseUrl}/api/v1/auth/login`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
          body: JSON.stringify({ email, password }),
          signal: AbortSignal.timeout(AUTH_REQUEST_TIMEOUT_MS),
        });
        payload = await loginResponse.json().catch(() => null);
      } catch (err) {
        console.warn(`Swagger auth upstream login error: ${err.message}`);
        return res.status(503).type('html').send(renderLoginPage({
          email,
          errorMessage: 'Dịch vụ xác thực (auth-service) tạm thời không khả dụng.',
        }));
      }

      if (!loginResponse.ok) {
        return res.status(401).type('html').send(renderLoginPage({
          email,
          errorMessage: 'Email hoặc mật khẩu không đúng, hoặc tài khoản bị khóa.',
        }));
      }

      const user = payload?.data?.user || payload?.user;
      if (!user || !isAuthorizedUser(user.email, user.roles, allowedEmails)) {
        return res.status(403).type('html').send(renderLoginPage({
          email,
          errorMessage: 'Tài khoản này chưa nằm trong danh sách SWAGGER_ALLOWED_EMAILS hoặc ROLE_ADMIN.',
        }));
      }

      const token = signSession(
        {
          email: String(user.email).trim().toLowerCase(),
          roles: Array.isArray(user.roles) ? user.roles : [],
          exp: Date.now() + sessionTtlMs,
        },
        signingKey
      );
      res.setHeader('Set-Cookie', buildCookieHeader({
        value: token,
        maxAgeSeconds: Math.floor(sessionTtlMs / 1000),
        secure: isHttpsRequest(req),
      }));
      return res.redirect(302, '/docs/');
    }
  );

  router.post(LOGOUT_PATH, (req, res) => {
    res.setHeader('Set-Cookie', buildCookieHeader({
      value: '',
      maxAgeSeconds: 0,
      secure: isHttpsRequest(req),
    }));
    return res.redirect(302, LOGIN_PATH);
  });

  const requireSwaggerSession = (req, res, next) => {
    const requestPath = `${req.baseUrl || ''}${req.path || ''}`;
    if (requestPath === LOGIN_PATH || requestPath === LOGOUT_PATH) {
      return next();
    }
    const session = readValidSession(req);
    if (session) {
      req.swaggerUser = session;
      return next();
    }
    if (shouldReturnJsonUnauthorized(req)) {
      return res.status(401).json({
        error: {
          code: 'SWAGGER_UNAUTHORIZED',
          message: 'Vui lòng đăng nhập tại /docs/login để xem tài liệu Swagger.',
        },
      });
    }
    return res.redirect(302, LOGIN_PATH);
  };

  router.use(['/docs', '/swagger-ui.html', '/swagger-ui'], requireSwaggerSession);
}

module.exports = {
  COOKIE_NAME,
  LOGIN_PATH,
  LOGOUT_PATH,
  attachSwaggerAuth,
  isSwaggerAuthEnabled,
  isAuthorizedUser,
  parseAllowedEmails,
  signSession,
  verifySession,
};
