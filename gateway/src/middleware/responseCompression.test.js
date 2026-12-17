'use strict';

const http = require('http');
const zlib = require('zlib');
const express = require('express');
const createProxy = require('./proxy');
const {
  createResponseCompression,
  acceptsGzip,
  isCompressibleContentType,
} = require('./responseCompression');

function requestRaw(port, path, headers = {}) {
  return new Promise((resolve, reject) => {
    const req = http.request({
      hostname: '127.0.0.1',
      port,
      path,
      method: 'GET',
      headers,
    }, (res) => {
      const chunks = [];
      res.on('data', (chunk) => chunks.push(chunk));
      res.on('end', () => {
        resolve({
          statusCode: res.statusCode,
          headers: res.headers,
          body: Buffer.concat(chunks),
        });
      });
    });
    req.on('error', reject);
    req.end();
  });
}

describe('responseCompression middleware (G4)', () => {
  afterAll(() => {
    createProxy.destroyUpstreamAgents();
  });

  test('parses Accept-Encoding gzip preference accurately', () => {
    expect(acceptsGzip('gzip, deflate, br')).toBe(true);
    expect(acceptsGzip('br;q=1.0, gzip;q=0.5')).toBe(true);
    expect(acceptsGzip('gzip;q=0')).toBe(false);
    expect(acceptsGzip('identity')).toBe(false);
    expect(acceptsGzip(undefined)).toBe(false);
  });

  test('identifies compressible content types and excludes SSE and binaries', () => {
    expect(isCompressibleContentType('application/json; charset=utf-8')).toBe(true);
    expect(isCompressibleContentType('text/plain')).toBe(true);
    expect(isCompressibleContentType('application/problem+json')).toBe(true);
    expect(isCompressibleContentType('text/event-stream')).toBe(false);
    expect(isCompressibleContentType('application/pdf')).toBe(false);
    expect(isCompressibleContentType('image/png')).toBe(false);
  });

  test('compresses JSON payloads >= 1KB and skips payloads < 1KB', async () => {
    const largePayload = { items: Array.from({ length: 60 }, (_, i) => ({ id: i, title: `Backend Engineer ${i}` })) };
    const smallPayload = { status: 'ok' };

    const app = express();
    app.use(createResponseCompression({ enabled: true, thresholdBytes: 1024 }));
    app.get('/large', (_req, res) => {
      res.setHeader('ETag', '"strong-tag"');
      res.json(largePayload);
    });
    app.get('/small', (_req, res) => {
      res.json(smallPayload);
    });

    const server = app.listen(0, '127.0.0.1');
    await new Promise((resolve) => server.once('listening', resolve));
    try {
      const largeRes = await requestRaw(server.address().port, '/large', { 'Accept-Encoding': 'gzip' });
      expect(largeRes.statusCode).toBe(200);
      expect(largeRes.headers['content-encoding']).toBe('gzip');
      expect(largeRes.headers.vary).toContain('Accept-Encoding');
      expect(largeRes.headers.etag).toBe('W/"strong-tag"');
      const unzipped = JSON.parse(zlib.gunzipSync(largeRes.body).toString('utf8'));
      expect(unzipped).toEqual(largePayload);

      const smallRes = await requestRaw(server.address().port, '/small', { 'Accept-Encoding': 'gzip' });
      expect(smallRes.statusCode).toBe(200);
      expect(smallRes.headers['content-encoding']).toBeUndefined();
      expect(JSON.parse(smallRes.body.toString('utf8'))).toEqual(smallPayload);
    } finally {
      server.closeAllConnections();
      await new Promise((resolve) => server.close(resolve));
    }
  });

  test('skips SSE responses and disabled compression rollback mode', async () => {
    const app = express();
    app.use('/sse', createResponseCompression({ enabled: true, thresholdBytes: 10 }));
    app.get('/sse', (_req, res) => {
      res.setHeader('Content-Type', 'text/event-stream');
      res.write(`data: ${'x'.repeat(2048)}\n\n`);
      res.end();
    });

    app.use('/disabled', createResponseCompression({ enabled: false, thresholdBytes: 10 }));
    app.get('/disabled', (_req, res) => {
      res.json({ data: 'x'.repeat(2048) });
    });

    const server = app.listen(0, '127.0.0.1');
    await new Promise((resolve) => server.once('listening', resolve));
    try {
      const sseRes = await requestRaw(server.address().port, '/sse', { 'Accept-Encoding': 'gzip' });
      expect(sseRes.headers['content-encoding']).toBeUndefined();
      expect(sseRes.body.toString('utf8')).toContain('data:');

      const disabledRes = await requestRaw(server.address().port, '/disabled', { 'Accept-Encoding': 'gzip' });
      expect(disabledRes.headers['content-encoding']).toBeUndefined();
    } finally {
      server.closeAllConnections();
      await new Promise((resolve) => server.close(resolve));
    }
  });

  test('compresses plaintext proxied JSON and does not double-compress upstream gzipped responses', async () => {
    const payload = JSON.stringify({ jobs: Array.from({ length: 50 }, (_, i) => ({ id: i, desc: 'Spring Boot Java' })) });
    const preCompressed = zlib.gzipSync(Buffer.from(payload, 'utf8'));

    const upstream = http.createServer((req, res) => {
      res.setHeader('Content-Type', 'application/json');
      if (req.url === '/api/v1/chat/compressed') {
        res.setHeader('Content-Encoding', 'gzip');
        res.end(preCompressed);
        return;
      }
      res.end(payload);
    });

    let gateway;
    try {
      await new Promise((resolve) => upstream.listen(0, '127.0.0.1', resolve));
      const app = express();
      app.use(createResponseCompression({ enabled: true, thresholdBytes: 1024 }));
      app.use('/api/v1', createProxy(`http://127.0.0.1:${upstream.address().port}`));
      gateway = app.listen(0, '127.0.0.1');
      await new Promise((resolve) => gateway.once('listening', resolve));

      const plainProxied = await requestRaw(gateway.address().port, '/api/v1/jobs', { 'Accept-Encoding': 'gzip' });
      expect(plainProxied.statusCode).toBe(200);
      expect(plainProxied.headers['content-encoding']).toBe('gzip');
      expect(zlib.gunzipSync(plainProxied.body).toString('utf8')).toBe(payload);

      const alreadyCompressed = await requestRaw(gateway.address().port, '/api/v1/chat/compressed', { 'Accept-Encoding': 'gzip' });
      expect(alreadyCompressed.statusCode).toBe(200);
      expect(alreadyCompressed.headers['content-encoding']).toBe('gzip');
      // Single gunzip must recover the original JSON (proving it was not double-compressed)
      expect(zlib.gunzipSync(alreadyCompressed.body).toString('utf8')).toBe(payload);
    } finally {
      createProxy.destroyUpstreamAgents();
      if (gateway) {
        gateway.closeAllConnections();
        await new Promise((resolve) => gateway.close(resolve));
      }
      upstream.closeAllConnections();
      await new Promise((resolve) => upstream.close(resolve));
    }
  });

  test('streams large (>16KB) chunked proxied responses without stalling on gzip backpressure', async () => {
    const chunkText = JSON.stringify({ title: 'Senior Backend Engineer', summary: 'A'.repeat(2048) });
    const chunks = Array.from({ length: 120 }, () => chunkText); // ~250 KB raw JSON
    const expected = `[${chunks.join(',')}]`;

    const upstream = http.createServer((_req, res) => {
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.write('[');
      let idx = 0;
      function pushNext() {
        while (idx < chunks.length) {
          const piece = idx === 0 ? chunks[idx] : `,${chunks[idx]}`;
          idx += 1;
          if (!res.write(piece)) {
            res.once('drain', pushNext);
            return;
          }
        }
        res.end(']');
      }
      pushNext();
    });

    let gateway;
    try {
      await new Promise((resolve) => upstream.listen(0, '127.0.0.1', resolve));
      const app = express();
      app.use(createResponseCompression({ enabled: true, thresholdBytes: 1024 }));
      app.use('/api/v1', createProxy(`http://127.0.0.1:${upstream.address().port}`));
      gateway = app.listen(0, '127.0.0.1');
      await new Promise((resolve) => gateway.once('listening', resolve));

      const response = await requestRaw(gateway.address().port, '/api/v1/export', { 'Accept-Encoding': 'gzip' });
      expect(response.statusCode).toBe(200);
      expect(response.headers['content-encoding']).toBe('gzip');
      expect(response.body.length).toBeLessThan(expected.length);
      expect(zlib.gunzipSync(response.body).toString('utf8')).toBe(expected);
    } finally {
      createProxy.destroyUpstreamAgents();
      if (gateway) {
        gateway.closeAllConnections();
        await new Promise((resolve) => gateway.close(resolve));
      }
      upstream.closeAllConnections();
      await new Promise((resolve) => upstream.close(resolve));
    }
  }, 5000);
});
