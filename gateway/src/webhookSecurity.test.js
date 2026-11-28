'use strict';

jest.mock('./routes', () => {
  const express = require('express');
  const router = express.Router();
  router.all('/api/v1/webhooks/*', (req, res) => {
    res.status(200).json({ ok: true, webhook: true });
  });
  router.all('/api/v1/orders/*', (req, res) => {
    res.status(200).json({ ok: true, order: true });
  });
  return router;
});

describe('Gateway webhook security and rate-limiting', () => {
  const originalApiMax = process.env.GATEWAY_RATE_LIMIT_MAX;
  const originalWebhookMax = process.env.GATEWAY_WEBHOOK_RATE_LIMIT_MAX;

  afterEach(() => {
    if (originalApiMax === undefined) delete process.env.GATEWAY_RATE_LIMIT_MAX;
    else process.env.GATEWAY_RATE_LIMIT_MAX = originalApiMax;

    if (originalWebhookMax === undefined) delete process.env.GATEWAY_WEBHOOK_RATE_LIMIT_MAX;
    else process.env.GATEWAY_WEBHOOK_RATE_LIMIT_MAX = originalWebhookMax;

    jest.resetModules();
  });

  test('applies dedicated webhook rate limit instead of general API limit and skips JWT blacklist', async () => {
    process.env.GATEWAY_RATE_LIMIT_MAX = '1';
    process.env.GATEWAY_WEBHOOK_RATE_LIMIT_MAX = '5';
    jest.resetModules();

    const app = require('./index');
    const server = app.listen(0, '127.0.0.1');
    try {
      await new Promise((resolve) => server.once('listening', resolve));
      const base = `http://127.0.0.1:${server.address().port}`;

      // General API endpoint is capped at 1 request
      const orderRes1 = await fetch(`${base}/api/v1/orders/test`);
      const orderRes2 = await fetch(`${base}/api/v1/orders/test`);
      expect(orderRes1.status).toBe(200);
      expect(orderRes2.status).toBe(429);

      // Webhook endpoint bypasses the 1-request general API limit and allows up to 5 requests
      for (let i = 0; i < 3; i += 1) {
        const webhookRes = await fetch(`${base}/api/v1/webhooks/momo`, {
          method: 'POST',
          headers: { Authorization: 'Bearer header.invalid.sig' },
        });
        expect(webhookRes.status).toBe(200);
      }
    } finally {
      server.closeAllConnections();
      await new Promise((resolve) => server.close(resolve));
    }
  });
});
