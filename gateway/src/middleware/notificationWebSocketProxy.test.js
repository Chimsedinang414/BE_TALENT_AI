'use strict';

const { EventEmitter } = require('events');
const attachNotificationWebSocketProxy = require('./notificationWebSocketProxy');

describe('notification WebSocket proxy', () => {
  test('forwards only the notification WebSocket endpoint', () => {
    const server = new EventEmitter();
    const upgrade = jest.fn();
    const factory = jest.fn(() => ({ upgrade }));
    attachNotificationWebSocketProxy(server, 'http://notification-service:3007', factory);

    const socket = { destroy: jest.fn() };
    const request = { url: '/ws/notifications?transport=websocket' };
    const head = Buffer.from([]);
    server.emit('upgrade', request, socket, head);

    expect(factory).toHaveBeenCalledWith(expect.objectContaining({
      target: 'http://notification-service:3007',
      ws: true,
      timeout: 0,
      proxyTimeout: 0,
    }));
    expect(upgrade).toHaveBeenCalledWith(request, socket, head);
    expect(socket.destroy).not.toHaveBeenCalled();
  });

  test('closes upgrade attempts to other paths', () => {
    const server = new EventEmitter();
    const upgrade = jest.fn();
    attachNotificationWebSocketProxy(server, 'http://notification-service:3007', () => ({ upgrade }));
    const socket = { destroy: jest.fn() };
    server.emit('upgrade', { url: '/ws/other' }, socket, Buffer.from([]));
    expect(socket.destroy).toHaveBeenCalledTimes(1);
    expect(upgrade).not.toHaveBeenCalled();
  });
});
