'use strict';

const fs = require('fs');
const path = require('path');
const express = require('express');
const swaggerUi = require('swagger-ui-dist');
const { parse } = require('yaml');
const { services } = require('../config/routes');
const { attachSwaggerAuth, isSwaggerAuthEnabled, LOGOUT_PATH } = require('../middleware/swaggerAuth');

const staticDocuments = [
  { key: 'admin', name: 'Admin API', file: path.join(__dirname, '..', 'openapi', 'admin-api.yaml') },
  { key: 'cv', name: 'CV Access', file: path.join(__dirname, '..', 'openapi', 'cv-access.yaml') },
];

const documents = [
  { key: 'auth', name: 'Auth Service' },
  { key: 'profile', name: 'Profile Service' },
  { key: 'company', name: 'Company Service' },
  { key: 'jobs', name: 'Job Posting Service' },
  { key: 'app', name: 'Application Service' },
  { key: 'ntf', name: 'Notification Service' },
  { key: 'chat', name: 'Chat Service' },
  { key: 'blog', name: 'Blog Service' },
  { key: 'pay', name: 'Payment Service' },
  { key: 'sub', name: 'Subscription Service' },
  { key: 'ai', name: 'AI Matching Service' },
];

// Dependency injection lets transport behavior be checked against a local upstream.
function createDocumentationRouter(upstreams = services, options = {}) {
  const router = express.Router({ strict: true });
  const docsEnabled = options.enabled ?? (String(process.env.SWAGGER_ENABLED || 'true').toLowerCase() !== 'false');
  if (!docsEnabled) {
    return router;
  }

  const authEnabled = isSwaggerAuthEnabled(options);
  if (authEnabled) {
    attachSwaggerAuth(router, upstreams, options);
  }

  const logoutControl = authEnabled
    ? `<form method="POST" action="${LOGOUT_PATH}" style="position:fixed;bottom:14px;right:18px;z-index:9999;">`
      + '<button type="submit" style="padding:7px 12px;border-radius:6px;border:1px solid #475569;background:#1e293b;color:#f8fafc;cursor:pointer;font-size:12px;">'
      + 'Đăng xuất Swagger</button></form>'
    : '';

  router.get(['/docs', '/swagger-ui.html', '/swagger-ui/index.html'], (_req, res) => res.redirect('/docs/'));
  router.get('/docs/', (_req, res) => res.send(`<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>TalentAI API Documentation</title><link rel="stylesheet" href="/docs/assets/swagger-ui.css"></head>
<body>${logoutControl}<div id="swagger-ui"></div><script src="/docs/assets/swagger-ui-bundle.js"></script>
<script src="/docs/assets/swagger-ui-standalone-preset.js"></script><script src="/docs/initializer.js"></script></body></html>`));
  router.get('/docs/initializer.js', (_req, res) => {
    const options = {
      urls: [...staticDocuments, ...documents].map(({ key, name }) => ({ name, url: `/docs/openapi/${key}` })),
      'urls.primaryName': 'Admin API',
      dom_id: '#swagger-ui',
      deepLinking: true,
      validatorUrl: null,
    };
    res.type('application/javascript').send(`window.onload = function () {
      window.ui = SwaggerUIBundle(Object.assign(${JSON.stringify(options)}, {
        presets: [SwaggerUIBundle.presets.apis, SwaggerUIStandalonePreset],
        layout: 'StandaloneLayout'
      }));
    };`);
  });
  router.get('/docs/openapi/:service', async (req, res) => {
    const staticDocument = staticDocuments.find(({ key }) => key === req.params.service);
    if (staticDocument) {
      const specification = parse(fs.readFileSync(staticDocument.file, 'utf8'));
      specification.servers = [{ url: '/', description: 'TalentAI API Gateway' }];
      return res.set('Cache-Control', 'no-store').json(specification);
    }
    const document = documents.find(({ key }) => key === req.params.service);
    if (!document) return res.status(404).json({ error: { code: 'DOCUMENTATION_NOT_FOUND' } });
    try {
      const response = await fetch(`${upstreams[document.key].replace(/\/$/, '')}/v3/api-docs`, {
        signal: AbortSignal.timeout(30000),
        headers: { Accept: 'application/json' },
      });
      if (!response.ok) throw new Error(`OpenAPI upstream returned ${response.status}`);
      const specification = await response.json();
      if (!specification.openapi || !specification.paths) throw new Error('Invalid OpenAPI document');
      // Use the current gateway origin for Try it out, including in Docker.
      specification.servers = [{ url: '/', description: 'TalentAI API Gateway' }];
      for (const item of Object.values(specification.paths)) {
        if (!item || typeof item !== 'object') continue;
        delete item.servers;
        for (const method of ['get', 'put', 'post', 'delete', 'options', 'head', 'patch', 'trace']) {
          if (item[method]) delete item[method].servers;
        }
      }
      res.set('Cache-Control', 'no-store').json(specification);
    } catch (error) {
      console.warn(`Documentation unavailable for ${document.name}: ${error.message}`);
      res.status(503).json({ error: {
        code: 'DOCUMENTATION_UNAVAILABLE',
        message: `${document.name} documentation is unavailable. Check that the service is running.`,
      } });
    }
  });
  router.use('/docs/assets', express.static(swaggerUi.getAbsoluteFSPath(), { index: false }));
  return router;
}

module.exports = createDocumentationRouter();
module.exports.createDocumentationRouter = createDocumentationRouter;
