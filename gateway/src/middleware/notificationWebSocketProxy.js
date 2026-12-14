'use strict';

const { createProxyMiddleware } = require('http-proxy-middleware');

/**
 * Attaches HTTP Upgrade WebSocket proxies for allowed realtime STOMP endpoints.
 * Accepts either a single notification target string (legacy signature) or a { path -> targetUrl } map.
 */
function attachNotificationWebSocketProxy(server, targetOrRoutes, createProxy = createProxyMiddleware) {
  const routeMap = typeof targetOrRoutes === 'string'
    ? { '/ws/notifications': targetOrRoutes }
    : (targetOrRoutes || {});

  const proxiesByPath = new Map();
  for (const [wsPath, target] of Object.entries(routeMap)) {
    if (!target) continue;
    proxiesByPath.set(wsPath, createProxy({
      target,
      changeOrigin: true,
      ws: true,
      proxyTimeout: 0,
      timeout: 0,
      on: {
        error: (error, _request, socket) => {
          console.error(JSON.stringify({
            level: 'error',
            path: wsPath,
            target,
            code: error.code || 'WEBSOCKET_PROXY_ERROR',
            message: `WebSocket proxy failed for ${wsPath}: ${error.message}`,
            timestamp: new Date().toISOString(),
          }));
          if (socket && !socket.destroyed) socket.destroy();
        },
      },
    }));
  }

  server.on('upgrade', (request, socket, head) => {
    const pathname = new URL(request.url, 'http://gateway.local').pathname;
    const matchedProxy = proxiesByPath.get(pathname);
    if (!matchedProxy) {
      socket.destroy();
      return;
    }
    matchedProxy.upgrade(request, socket, head);
  });

  return proxiesByPath.size === 1 ? [...proxiesByPath.values()][0] : proxiesByPath;
}

module.exports = attachNotificationWebSocketProxy;
