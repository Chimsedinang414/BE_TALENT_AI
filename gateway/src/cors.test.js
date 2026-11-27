'use strict';

describe('Gateway CORS configuration', () => {
  const originalFrontendUrl = process.env.FRONTEND_URL;
  const originalCorsOrigins = process.env.CORS_ORIGINS;

  afterEach(() => {
    if (originalFrontendUrl === undefined) delete process.env.FRONTEND_URL;
    else process.env.FRONTEND_URL = originalFrontendUrl;

    if (originalCorsOrigins === undefined) delete process.env.CORS_ORIGINS;
    else process.env.CORS_ORIGINS = originalCorsOrigins;

    jest.resetModules();
  });

  test('allows origins from both FRONTEND_URL and CORS_ORIGINS', async () => {
    process.env.FRONTEND_URL = 'https://talentai.me';
    process.env.CORS_ORIGINS = 'https://www.talentai.me, https://talentai.me';
    jest.resetModules();

    const app = require('./index');
    const server = app.listen(0, '127.0.0.1');
    try {
      await new Promise((resolve) => server.once('listening', resolve));
      const base = `http://127.0.0.1:${server.address().port}`;

      const resMain = await fetch(`${base}/health`, {
        headers: { Origin: 'https://talentai.me' },
      });
      expect(resMain.status).toBe(200);
      expect(resMain.headers.get('access-control-allow-origin')).toBe('https://talentai.me');

      const resWww = await fetch(`${base}/health`, {
        headers: { Origin: 'https://www.talentai.me' },
      });
      expect(resWww.status).toBe(200);
      expect(resWww.headers.get('access-control-allow-origin')).toBe('https://www.talentai.me');
    } finally {
      server.closeAllConnections();
      await new Promise((resolve) => server.close(resolve));
    }
  });
});
