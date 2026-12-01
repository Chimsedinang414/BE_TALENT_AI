'use strict';

const { createProxyMiddleware } = require('http-proxy-middleware');

function attachNotificationWebSocketProxy(server, target, createProxy = createProxyMiddleware) {
  const proxy = createProxy({
    target,
    changeOrigin: true,
    ws: true,
    proxyTimeout: 0,
    timeout: 0,
    on: {
      error: (error, _request, socket) => {
        console.error(JSON.stringify({
          level: 'error',
          target,
          code: error.code || 'WEBSOCKET_PROXY_ERROR',
          message: `Notification WebSocket proxy failed: ${error.message}`,
          timestamp: new Date().toISOString(),
        }));
        if (socket && !socket.destroyed) socket.destroy();
      },
    },
  });

  server.on('upgrade', (request, socket, head) => {
    const path = new URL(request.url, 'http://gateway.local').pathname;
    if (path !== '/ws/notifications') {
      socket.destroy();
      return;
    }
    proxy.upgrade(request, socket, head);
  });
  return proxy;
}

module.exports = attachNotificationWebSocketProxy;
