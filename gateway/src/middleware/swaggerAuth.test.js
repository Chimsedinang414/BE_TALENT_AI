'use strict';

const crypto = require('crypto');
const express = require('express');
const helmet = require('helmet');
const http = require('http');

const { createDocumentationRouter } = require('../routes/documentation');
const {
  COOKIE_NAME,
  LOGIN_PATH,
  LOGOUT_PATH,
  parseAllowedEmails,
  signSession,
  verifySession,
} = require('./swaggerAuth');

function listen(server) {
  return new Promise((resolve) => server.listen(0, '127.0.0.1', () => resolve(server.address().port)));
}

function close(server) {
  return new Promise((resolve, reject) => server.close((err) => (err ? reject(err) : resolve())));
}

function extractCookiePair(setCookieHeader) {
  if (!setCookieHeader) return '';
  return setCookieHeader.split(';')[0];
}

describe('Swagger HttpOnly cookie authentication gate', () => {
  let mockUpstreamServer;
  let gatewayServer;
  let upstreamBaseUrl;
  let gatewayBaseUrl;
  const previousEnv = {};

  beforeEach(async () => {
    previousEnv.JWT_SECRET = process.env.JWT_SECRET;
    previousEnv.SWAGGER_SESSION_SECRET = process.env.SWAGGER_SESSION_SECRET;
    previousEnv.SWAGGER_SESSION_TTL_MS = process.env.SWAGGER_SESSION_TTL_MS;
    process.env.SWAGGER_SESSION_SECRET = '';
    process.env.JWT_SECRET = 'test-jwt-fallback-secret';
    process.env.SWAGGER_SESSION_TTL_MS = '';

    mockUpstreamServer = http.createServer((req, res) => {
      if (req.method === 'POST' && req.url === '/api/v1/auth/login') {
        let raw = '';
        req.on('data', (chunk) => {
          raw += chunk;
        });
        req.on('end', () => {
          const body = JSON.parse(raw || '{}');
          const email = String(body.email || '').trim().toLowerCase();
          if (body.password !== 'Secret123!') {
            res.writeHead(401, { 'Content-Type': 'application/json' });
            res.end(JSON.stringify({ error: { code: 'INVALID_CREDENTIALS', message: 'Invalid credentials' } }));
            return;
          }
          if (email === 'admin@talentai.me') {
            res.writeHead(200, { 'Content-Type': 'application/json' });
            res.end(JSON.stringify({
              success: true,
              data: {
                user: { id: '1', email: 'admin@talentai.me', roles: ['ADMIN'] },
              },
            }));
            return;
          }
          if (email === 'teammate@talentai.me' || email === 'outsider@talentai.me') {
            res.writeHead(200, { 'Content-Type': 'application/json' });
            res.end(JSON.stringify({
              success: true,
              data: {
                user: { id: '2', email, roles: ['CANDIDATE'] },
              },
            }));
            return;
          }
          res.writeHead(401, { 'Content-Type': 'application/json' });
          res.end(JSON.stringify({ error: { code: 'INVALID_CREDENTIALS' } }));
        });
        return;
      }

      if (req.method === 'GET' && req.url === '/v3/api-docs') {
        res.writeHead(200, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify({
          openapi: '3.0.1',
          info: { title: 'Mock Auth API', version: 'v1' },
          paths: { '/api/v1/auth/login': { post: { summary: 'Login' } } },
        }));
        return;
      }

      res.writeHead(404).end();
    });

    const upstreamPort = await listen(mockUpstreamServer);
    upstreamBaseUrl = `http://127.0.0.1:${upstreamPort}`;

    const app = express();
    app.use(helmet());
    app.use(createDocumentationRouter(
      {
        auth: upstreamBaseUrl,
        profile: upstreamBaseUrl,
        job: upstreamBaseUrl,
        company: upstreamBaseUrl,
        application: upstreamBaseUrl,
        ai: upstreamBaseUrl,
        payment: upstreamBaseUrl,
        subscription: upstreamBaseUrl,
        notification: upstreamBaseUrl,
      },
      {
        authEnabled: true,
        allowedEmails: 'TeamMate@TalentAI.me, reviewer@talentai.me',
      }
    ));

    const gatewayPort = await listen(gatewayServer = app.listen(0, '127.0.0.1'));
    gatewayBaseUrl = `http://127.0.0.1:${gatewayPort}`;
  });

  afterEach(async () => {
    await Promise.all([
      gatewayServer ? close(gatewayServer) : Promise.resolve(),
      mockUpstreamServer ? close(mockUpstreamServer) : Promise.resolve(),
    ]);
    gatewayServer = null;
    mockUpstreamServer = null;

    for (const key of ['JWT_SECRET', 'SWAGGER_SESSION_SECRET', 'SWAGGER_SESSION_TTL_MS']) {
      if (previousEnv[key] === undefined) {
        delete process.env[key];
      } else {
        process.env[key] = previousEnv[key];
      }
    }
  });

  test('redirects unauthenticated browser requests to /docs/login and returns 401 JSON for OpenAPI/initializer', async () => {
    const docsRes = await fetch(`${gatewayBaseUrl}/docs/`, { redirect: 'manual' });
    expect(docsRes.status).toBe(302);
    expect(docsRes.headers.get('location')).toBe(LOGIN_PATH);

    const legacyUiRes = await fetch(`${gatewayBaseUrl}/swagger-ui.html`, { redirect: 'manual' });
    expect(legacyUiRes.status).toBe(302);
    expect(legacyUiRes.headers.get('location')).toBe(LOGIN_PATH);

    const openApiRes = await fetch(`${gatewayBaseUrl}/docs/openapi/auth`, { redirect: 'manual' });
    expect(openApiRes.status).toBe(401);
    const openApiJson = await openApiRes.json();
    expect(openApiJson.error.code).toBe('SWAGGER_UNAUTHORIZED');

    const initRes = await fetch(`${gatewayBaseUrl}/docs/initializer.js`, { redirect: 'manual' });
    expect(initRes.status).toBe(401);
    const initJson = await initRes.json();
    expect(initJson.error.code).toBe('SWAGGER_UNAUTHORIZED');

    const loginPageRes = await fetch(`${gatewayBaseUrl}${LOGIN_PATH}`);
    expect(loginPageRes.status).toBe(200);
    const loginHtml = await loginPageRes.text();
    expect(loginHtml).toContain(`action="${LOGIN_PATH}"`);
    expect(loginHtml).not.toContain('<script');
  });

  test('rejects invalid credentials (401) and non-allowlisted non-admin user (403) without setting session cookie', async () => {
    const wrongPassRes = await fetch(`${gatewayBaseUrl}${LOGIN_PATH}`, {
      method: 'POST',
      redirect: 'manual',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({ email: 'teammate@talentai.me', password: 'WrongPassword' }),
    });
    expect(wrongPassRes.status).toBe(401);
    expect(wrongPassRes.headers.get('set-cookie')).toBeNull();

    const outsiderRes = await fetch(`${gatewayBaseUrl}${LOGIN_PATH}`, {
      method: 'POST',
      redirect: 'manual',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({ email: 'outsider@talentai.me', password: 'Secret123!' }),
    });
    expect(outsiderRes.status).toBe(403);
    expect(outsiderRes.headers.get('set-cookie')).toBeNull();
  });

  test('issues Path=/docs HttpOnly cookie for allowlisted user (case-insensitive) and unlocks Swagger docs until logout', async () => {
    const loginRes = await fetch(`${gatewayBaseUrl}${LOGIN_PATH}`, {
      method: 'POST',
      redirect: 'manual',
      headers: {
        'Content-Type': 'application/x-www-form-urlencoded',
        'X-Forwarded-Proto': 'https',
      },
      body: new URLSearchParams({ email: 'teammate@talentai.me', password: 'Secret123!' }),
    });

    expect(loginRes.status).toBe(302);
    expect(loginRes.headers.get('location')).toBe('/docs/');

    const setCookie = loginRes.headers.get('set-cookie');
    expect(setCookie).toContain(`${COOKIE_NAME}=`);
    expect(setCookie).toContain('Path=/docs');
    expect(setCookie).toContain('HttpOnly');
    expect(setCookie).toContain('SameSite=Lax');
    expect(setCookie).toContain('Secure');

    const cookieHeader = extractCookiePair(setCookie);

    const docsRes = await fetch(`${gatewayBaseUrl}/docs/`, {
      headers: { Cookie: cookieHeader },
    });
    expect(docsRes.status).toBe(200);
    const docsHtml = await docsRes.text();
    expect(docsHtml).toContain(`action="${LOGOUT_PATH}"`);

    const initRes = await fetch(`${gatewayBaseUrl}/docs/initializer.js`, {
      headers: { Cookie: cookieHeader },
    });
    expect(initRes.status).toBe(200);

    const openApiRes = await fetch(`${gatewayBaseUrl}/docs/openapi/auth`, {
      headers: { Cookie: cookieHeader },
    });
    expect(openApiRes.status).toBe(200);
    const openApiJson = await openApiRes.json();
    expect(openApiJson.info.title).toBe('Mock Auth API');

    const loginAlreadySignedInRes = await fetch(`${gatewayBaseUrl}${LOGIN_PATH}`, {
      redirect: 'manual',
      headers: { Cookie: cookieHeader },
    });
    expect(loginAlreadySignedInRes.status).toBe(302);
    expect(loginAlreadySignedInRes.headers.get('location')).toBe('/docs/');

    const logoutRes = await fetch(`${gatewayBaseUrl}${LOGOUT_PATH}`, {
      method: 'POST',
      redirect: 'manual',
      headers: { Cookie: cookieHeader },
    });
    expect(logoutRes.status).toBe(302);
    expect(logoutRes.headers.get('location')).toBe(LOGIN_PATH);
    expect(logoutRes.headers.get('set-cookie')).toContain('Max-Age=0');
  });

  test('allows ADMIN role without email allowlist and omits Secure attribute over plain HTTP', async () => {
    const loginRes = await fetch(`${gatewayBaseUrl}${LOGIN_PATH}`, {
      method: 'POST',
      redirect: 'manual',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({ email: 'admin@talentai.me', password: 'Secret123!' }),
    });

    expect(loginRes.status).toBe(302);
    const setCookie = loginRes.headers.get('set-cookie');
    expect(setCookie).toContain(`${COOKIE_NAME}=`);
    expect(setCookie).toContain('HttpOnly');
    expect(setCookie).not.toContain('Secure');
  });

  test('SWAGGER_ENABLED=false disables documentation routes completely', async () => {
    const app = express();
    app.use(createDocumentationRouter({ auth: upstreamBaseUrl }, { enabled: false }));
    const disabledServer = app.listen(0, '127.0.0.1');
    const port = await listen(disabledServer);
    try {
      const res = await fetch(`http://127.0.0.1:${port}/docs/`, { redirect: 'manual' });
      expect(res.status).toBe(404);
    } finally {
      await close(disabledServer);
    }
  });

  test('verifySession rejects tampered signatures, expired tokens, and removed emails', () => {
    const signingKey = crypto.randomBytes(32);
    const allowedEmails = parseAllowedEmails('teammate@talentai.me');

    const validToken = signSession(
      { email: 'teammate@talentai.me', roles: ['CANDIDATE'], exp: Date.now() + 60_000 },
      signingKey
    );
    expect(verifySession(validToken, signingKey, allowedEmails).email).toBe('teammate@talentai.me');

    const [encoded, sig] = validToken.split('.');
    const flippedSig = `${sig.slice(0, -1)}${sig.endsWith('A') ? 'B' : 'A'}`;
    expect(verifySession(`${encoded}.${flippedSig}`, signingKey, allowedEmails)).toBeNull();

    const expiredToken = signSession(
      { email: 'teammate@talentai.me', roles: ['CANDIDATE'], exp: Date.now() - 1_000 },
      signingKey
    );
    expect(verifySession(expiredToken, signingKey, allowedEmails)).toBeNull();

    const emptyAllowlist = parseAllowedEmails('');
    expect(verifySession(validToken, signingKey, emptyAllowlist)).toBeNull();
  });
});
