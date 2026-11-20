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
