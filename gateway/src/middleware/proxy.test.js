'use strict';

const http = require('http');
const express = require('express');
const createProxy = require('./proxy');

test('preserves the mounted API prefix and query string when forwarding', async () => {
  const upstream = http.createServer((req, res) => {
    res.setHeader('Content-Type', 'application/json');
    res.end(JSON.stringify({ url: req.url, correlation: req.headers['x-correlation-id'] }));
  });
  let gateway;
  try {
    await new Promise(resolve => upstream.listen(0, '127.0.0.1', resolve));
    const app = express();
    app.use((req, _res, next) => { req.correlationId = 'local-test'; next(); });
    app.use('/api/v1/auth', createProxy(`http://127.0.0.1:${upstream.address().port}`));
    gateway = app.listen(0, '127.0.0.1');
    await new Promise(resolve => gateway.once('listening', resolve));
    const response = await fetch(`http://127.0.0.1:${gateway.address().port}/api/v1/auth/login?source=local`);
    expect(await response.json()).toEqual({ url: '/api/v1/auth/login?source=local', correlation: 'local-test' });
  } finally {
    if (gateway) {
      gateway.closeAllConnections();
      await new Promise(resolve => gateway.close(resolve));
    }
    upstream.closeAllConnections();
    await new Promise(resolve => upstream.close(resolve));
  }
});

test('does not trip circuit breaker when upstream returns 502 Bad Gateway', async () => {
  let hits = 0;
  const upstream = http.createServer((_req, res) => {
    hits += 1;
    res.statusCode = 502;
    res.setHeader('Content-Type', 'application/json');
    res.end(JSON.stringify({ error: { code: 'PAYMENT_GATEWAY_ERROR' } }));
  });
  let gateway;
  try {
    await new Promise(resolve => upstream.listen(0, '127.0.0.1', resolve));
    const target = `http://127.0.0.1:${upstream.address().port}`;
    const app = express();
    app.use('/api/v1/orders', createProxy(target));
    gateway = app.listen(0, '127.0.0.1');
    await new Promise(resolve => gateway.once('listening', resolve));

    for (let i = 0; i < 6; i += 1) {
      const response = await fetch(`http://127.0.0.1:${gateway.address().port}/api/v1/orders`, {
        method: 'POST',
      });
      expect(response.status).toBe(502);
    }

    expect(hits).toBe(6);
    expect(createProxy.getCircuitBreakerStates()[target].state).toBe('CLOSED');
  } finally {
    if (gateway) {
      gateway.closeAllConnections();
      await new Promise(resolve => gateway.close(resolve));
    }
    upstream.closeAllConnections();
    await new Promise(resolve => upstream.close(resolve));
  }
});

test('trips circuit breaker to OPEN after repeated 503 responses', async () => {
  let hits = 0;
  const upstream = http.createServer((_req, res) => {
    hits += 1;
    res.statusCode = 503;
    res.end('unavailable');
  });
  let gateway;
  try {
    await new Promise(resolve => upstream.listen(0, '127.0.0.1', resolve));
    const target = `http://127.0.0.1:${upstream.address().port}`;
    const app = express();
    app.use('/api/v1/orders', createProxy(target));
    gateway = app.listen(0, '127.0.0.1');
    await new Promise(resolve => gateway.once('listening', resolve));

    for (let i = 0; i < 5; i += 1) {
      const response = await fetch(`http://127.0.0.1:${gateway.address().port}/api/v1/orders`);
      expect(response.status).toBe(503);
    }

    const blockedResponse = await fetch(`http://127.0.0.1:${gateway.address().port}/api/v1/orders`);
    expect(blockedResponse.status).toBe(503);
    expect(await blockedResponse.json()).toMatchObject({
      error: { code: 'SERVICE_UNAVAILABLE' },
    });
    expect(hits).toBe(5);
    expect(createProxy.getCircuitBreakerStates()[target].state).toBe('OPEN');
  } finally {
    if (gateway) {
      gateway.closeAllConnections();
      await new Promise(resolve => gateway.close(resolve));
    }
    upstream.closeAllConnections();
    await new Promise(resolve => upstream.close(resolve));
  }
});

test('allows a matching request to outlive a shorter default proxy timeout', async () => {
  const oldTimeout = process.env.GATEWAY_PROXY_TIMEOUT_MS;
  process.env.GATEWAY_PROXY_TIMEOUT_MS = '20';
  let customProxy;
  jest.isolateModules(() => { customProxy = require('./proxy'); });
  if (oldTimeout === undefined) delete process.env.GATEWAY_PROXY_TIMEOUT_MS;
  else process.env.GATEWAY_PROXY_TIMEOUT_MS = oldTimeout;
  const upstream = http.createServer((_req, res) => {
    setTimeout(() => res.end('scored'), 120);
  });
  let gateway;
  try {
    await new Promise(resolve => upstream.listen(0, '127.0.0.1', resolve));
    const app = express();
    app.use('/api/v1/matching', customProxy(`http://127.0.0.1:${upstream.address().port}`, {
      proxyTimeoutMs: 2000, requestTimeoutMs: 2500,
    }));
    gateway = app.listen(0, '127.0.0.1');
    await new Promise(resolve => gateway.once('listening', resolve));
    const response = await fetch(`http://127.0.0.1:${gateway.address().port}/api/v1/matching/previews`);
    expect(response.status).toBe(200);
    expect(await response.text()).toBe('scored');
  } finally {
    if (customProxy && typeof customProxy.destroyUpstreamAgents === 'function') {
      customProxy.destroyUpstreamAgents();
    }
    if (gateway) {
      gateway.closeAllConnections();
      await new Promise(resolve => gateway.close(resolve));
    }
    upstream.closeAllConnections();
    await new Promise(resolve => upstream.close(resolve));
  }
});

test('reuses upstream keep-alive TCP connections across sequential requests (G1)', async () => {
  let upstreamConnections = 0;
  const upstream = http.createServer((req, res) => {
    res.setHeader('Content-Type', 'application/json');
    res.end(JSON.stringify({ ok: true, connection: req.headers.connection }));
  });
  upstream.on('connection', () => {
    upstreamConnections += 1;
  });

  let gateway;
  try {
    await new Promise(resolve => upstream.listen(0, '127.0.0.1', resolve));
    const app = express();
    app.use('/api/v1/jobs', createProxy(`http://127.0.0.1:${upstream.address().port}`));
    gateway = app.listen(0, '127.0.0.1');
    await new Promise(resolve => gateway.once('listening', resolve));

    for (let i = 0; i < 5; i += 1) {
      const response = await fetch(`http://127.0.0.1:${gateway.address().port}/api/v1/jobs`);
      expect(response.status).toBe(200);
      expect(await response.json()).toMatchObject({ ok: true, connection: 'keep-alive' });
    }

    expect(upstreamConnections).toBe(1);
    expect(createProxy.getUpstreamAgents().enabled).toBe(true);
  } finally {
    createProxy.destroyUpstreamAgents();
    if (gateway) {
      gateway.closeAllConnections();
      await new Promise(resolve => gateway.close(resolve));
    }
    upstream.closeAllConnections();
    await new Promise(resolve => upstream.close(resolve));
  }
});

test('disables shared keep-alive agent when GATEWAY_UPSTREAM_KEEPALIVE=false (G1 rollback)', () => {
  const prev = process.env.GATEWAY_UPSTREAM_KEEPALIVE;
  process.env.GATEWAY_UPSTREAM_KEEPALIVE = 'false';
  let rolledBackProxy;
  jest.isolateModules(() => { rolledBackProxy = require('./proxy'); });
  if (prev === undefined) delete process.env.GATEWAY_UPSTREAM_KEEPALIVE;
  else process.env.GATEWAY_UPSTREAM_KEEPALIVE = prev;

  expect(rolledBackProxy.getUpstreamAgents()).toMatchObject({
    enabled: false,
    http: null,
    https: null,
  });
});

afterAll(() => {
  createProxy.destroyUpstreamAgents();
});
