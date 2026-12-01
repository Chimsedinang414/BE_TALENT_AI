'use strict';

const http = require('http');
const express = require('express');
const helmet = require('helmet');
const { createDocumentationRouter } = require('./documentation');

test('mounts documentation in the production gateway before its 404 handler', async () => {
  const app = require('../index');
  const server = app.listen(0, '127.0.0.1');
  try {
    await new Promise(resolve => server.once('listening', resolve));
    const base = `http://127.0.0.1:${server.address().port}`;
    const page = await fetch(`${base}/docs/`);
    expect(page.status).toBe(200);
    expect(await page.text()).toContain('/docs/initializer.js');
    const assets = await fetch(`${base}/docs/assets/swagger-ui-bundle.js`);
    expect(assets.status).toBe(200);
    await assets.arrayBuffer();
    const alias = await fetch(`${base}/swagger-ui.html`);
    expect(alias.url).toBe(`${base}/docs/`);
    await alias.text();
    const missing = await fetch(`${base}/unknown-endpoint`);
    expect(missing.status).toBe(404);
    await missing.arrayBuffer();
  } finally {
    await new Promise(resolve => {
      server.close(resolve);
      server.closeAllConnections();
    });
  }
});

test('serves local Swagger assets and fetches service specs with gateway servers', async () => {
  const upstream = http.createServer((req, res) => {
    if (req.url !== '/v3/api-docs') { res.writeHead(404).end(); return; }
    res.setHeader('Content-Type', 'application/json');
    res.end(JSON.stringify({ openapi: '3.0.3', info: { title: 'Auth', version: '1' },
      servers: [{ url: 'http://auth-service:3001' }],
      paths: { '/api/v1/auth/login': { servers: [{ url: 'http://wrong-host' }],
        post: { servers: [{ url: 'http://wrong-host' }], responses: { 200: { description: 'OK' } } } } },
    }));
  });
  let gateway;
  try {
    await new Promise(resolve => upstream.listen(0, '127.0.0.1', resolve));
    const app = express();
    app.use(helmet());
    app.use(createDocumentationRouter({
      auth: `http://127.0.0.1:${upstream.address().port}`,
      pay: 'http://127.0.0.1:1',
      ai: 'http://127.0.0.1:1',
    }));
    gateway = app.listen(0, '127.0.0.1');
    await new Promise(resolve => gateway.once('listening', resolve));
    const base = `http://127.0.0.1:${gateway.address().port}`;
    const page = await fetch(`${base}/docs`);
    expect(page.url).toBe(`${base}/docs/`);
    expect(page.headers.get('content-security-policy')).toContain("script-src 'self'");
    expect(await page.text()).toContain('/docs/initializer.js');
    expect((await fetch(`${base}/docs/assets/swagger-ui-bundle.js`)).status).toBe(200);
    const initializer = await (await fetch(`${base}/docs/initializer.js`)).text();
    expect(initializer.match(/\/docs\/openapi\//g)).toHaveLength(11);
    const adminSpec = await (await fetch(`${base}/docs/openapi/admin`)).json();
    expect(adminSpec.info.title).toBe('TalentAI Admin API');
    expect(adminSpec.paths['/api/v1/admin/users'].get.operationId).toBe('listAdminUsers');
    expect(adminSpec.servers).toEqual([{ url: '/', description: 'TalentAI API Gateway' }]);
    const spec = await (await fetch(`${base}/docs/openapi/auth`)).json();
    expect(spec.servers).toEqual([{ url: '/', description: 'TalentAI API Gateway' }]);
    expect(spec.paths['/api/v1/auth/login'].servers).toBeUndefined();
    expect(spec.paths['/api/v1/auth/login'].post.servers).toBeUndefined();
    expect((await fetch(`${base}/docs/openapi/unknown`)).status).toBe(404);
    expect((await fetch(`${base}/docs/openapi/pay`)).status).toBe(503);
    expect((await fetch(`${base}/docs/openapi/ai`)).status).toBe(503);
  } finally {
    for (const server of [gateway, upstream]) {
      if (!server) continue;
      server.closeAllConnections();
      await new Promise(resolve => server.close(resolve));
    }
  }
});
