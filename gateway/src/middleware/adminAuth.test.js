'use strict';

const adminAuth = require('./adminAuth');

describe('adminAuth middleware', () => {
  let req;
  let res;
  let next;

  beforeEach(() => {
    req = {};
    res = {
      status: jest.fn().mockReturnThis(),
      json: jest.fn().mockReturnThis(),
    };
    next = jest.fn();
  });

  test('returns 401 when req.jwtPayload is missing', () => {
    adminAuth(req, res, next);
    expect(next).not.toHaveBeenCalled();
    expect(res.status).toHaveBeenCalledWith(401);
  });

  test('returns 403 when user does not have ADMIN role', () => {
    req.jwtPayload = { sub: 'u1', roles: ['CANDIDATE', 'RECRUITER'] };
    adminAuth(req, res, next);
    expect(next).not.toHaveBeenCalled();
    expect(res.status).toHaveBeenCalledWith(403);
  });

  test('calls next when user has ADMIN or ROLE_ADMIN', () => {
    req.jwtPayload = { sub: 'a1', roles: ['ADMIN'] };
    adminAuth(req, res, next);
    expect(next).toHaveBeenCalledTimes(1);

    next.mockClear();
    req.jwtPayload = { sub: 'a2', roles: ['ROLE_ADMIN'] };
    adminAuth(req, res, next);
    expect(next).toHaveBeenCalledTimes(1);
  });
});
