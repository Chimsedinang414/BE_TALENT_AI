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
