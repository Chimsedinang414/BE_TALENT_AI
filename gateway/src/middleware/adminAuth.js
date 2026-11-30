'use strict';

/**
 * Defense-in-depth middleware requiring ADMIN role for /api/v1/admin/** routes.
 * Relies on jwtVerify having populated req.jwtPayload when JWT_SECRET is configured.
 */
function adminAuth(req, res, next) {
  const payload = req.jwtPayload;
  if (!payload) {
    return res.status(401).json({
      error: {
        code: 'UNAUTHORIZED',
        message: 'Authentication required',
        timestamp: new Date().toISOString(),
      },
    });
  }

  const roles = Array.isArray(payload.roles) ? payload.roles : [];
  const isAdmin = roles.some((role) => role === 'ADMIN' || role === 'ROLE_ADMIN');
  if (!isAdmin) {
    return res.status(403).json({
      error: {
        code: 'FORBIDDEN',
        message: 'Insufficient permissions',
        timestamp: new Date().toISOString(),
      },
    });
  }

  return next();
}

module.exports = adminAuth;
