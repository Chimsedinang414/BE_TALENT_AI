'use strict';

const http = require('http');

test('routes admin document verification through the company service', async () => {
  const upstream = http.createServer((req, res) => {
    req.resume();
    req.on('end', () => {
      res.setHeader('Content-Type', 'application/json');
      res.end(JSON.stringify({ method: req.method, path: req.url }));
    });
  });
  const previousUrl = process.env.COMPANY_SERVICE_URL;
  let gateway;
  try {
    await new Promise(resolve => upstream.listen(0, '127.0.0.1', resolve));
    process.env.COMPANY_SERVICE_URL = `http://127.0.0.1:${upstream.address().port}`;
    jest.resetModules();
    const express = require('express');
    const app = express();
    app.use(require('./index'));
    gateway = app.listen(0, '127.0.0.1');
    await new Promise(resolve => gateway.once('listening', resolve));
    const path = '/api/v1/admin/documents/00000000-0000-0000-0000-000000000001/verification';
    const response = await fetch(`http://127.0.0.1:${gateway.address().port}${path}`, {
      method: 'PATCH',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ status: 'VERIFIED' }),
    });
    expect(response.status).toBe(200);
    expect(await response.json()).toEqual({ method: 'PATCH', path });
  } finally {
    if (previousUrl === undefined) delete process.env.COMPANY_SERVICE_URL;
    else process.env.COMPANY_SERVICE_URL = previousUrl;
    if (gateway) {
      gateway.closeAllConnections();
      await new Promise(resolve => gateway.close(resolve));
    }
    upstream.closeAllConnections();
    await new Promise(resolve => upstream.close(resolve));
  }
});
