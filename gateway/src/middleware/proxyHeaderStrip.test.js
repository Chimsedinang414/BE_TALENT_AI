'use strict';

jest.mock('http-proxy-middleware', () => {
  let lastConfig = null;
  return {
    createProxyMiddleware: (config) => {
      lastConfig = config;
      return (_req, _res, next) => next();
    },
    __getLastConfig: () => lastConfig,
  };
});

const proxyMiddleware = require('http-proxy-middleware');
const createProxy = require('./proxy');

describe('proxy header sanitization', () => {
  test('strips client-supplied x-user-* and x-internal-secret headers and injects verified jwtPayload headers', () => {
    createProxy('http://localhost:3001');
    const config = proxyMiddleware.__getLastConfig();

    const removed = [];
    const set = {};
    const proxyReq = {
      removeHeader: (name) => removed.push(name.toLowerCase()),
      setHeader: (name, value) => { set[name] = value; },
    };
    const req = {
      headers: {
        'x-user-id': 'spoofed-id',
        'x-user-roles': 'ADMIN',
        'x-internal-secret': 'spoofed-secret',
      },
      correlationId: 'corr-1',
      jwtPayload: {
        sub: 'real-user-id',
        roles: ['CANDIDATE'],
      },
    };

    config.on.proxyReq(proxyReq, req);

    expect(removed).toEqual(expect.arrayContaining(['x-internal-secret', 'x-user-id', 'x-user-roles']));
    expect(set['X-User-Id']).toBe('real-user-id');
    expect(set['X-User-Roles']).toBe('CANDIDATE');
    expect(set['X-Correlation-ID']).toBe('corr-1');
  });
});
