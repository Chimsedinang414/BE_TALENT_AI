'use strict';

const { routes, services } = require('./routes');

describe('Gateway route ordering', () => {
  test.each(['/api/v1/admin/locations', '/api/v1/admin/locations/1', '/api/v1/admin/locations/1/usage'])(
    'routes %s to company-service', (path) => {
      const route = routes.find((r) => path === r.prefix || path.startsWith(`${r.prefix}/`));
      expect(route).toBeDefined();
      expect(route.target).toBe(services.company);
    });
  test('routes /api/v1/admin/users to auth-service before /api/v1/auth or any /api/v1/users', () => {
    const adminUsersIdx = routes.findIndex((r) => r.prefix === '/api/v1/admin/users');
    const authIdx = routes.findIndex((r) => r.prefix === '/api/v1/auth');
    const usersIdx = routes.findIndex((r) => r.prefix === '/api/v1/users');

    expect(adminUsersIdx).toBeGreaterThanOrEqual(0);
    expect(routes[adminUsersIdx].target).toBe(services.auth);
    expect(adminUsersIdx).toBeLessThan(authIdx);
    if (usersIdx !== -1) {
      expect(adminUsersIdx).toBeLessThan(usersIdx);
    }
  });

  test('routes /api/v1/admin/companies to company-service before /api/v1/companies', () => {
    const adminCompaniesIdx = routes.findIndex((r) => r.prefix === '/api/v1/admin/companies');
    const companiesIdx = routes.findIndex((r) => r.prefix === '/api/v1/companies');

    expect(adminCompaniesIdx).toBeGreaterThanOrEqual(0);
    expect(routes[adminCompaniesIdx].target).toBe(services.company);
    if (companiesIdx !== -1) {
      expect(adminCompaniesIdx).toBeLessThan(companiesIdx);
    }
  });

  test('routes /api/v1/admin/jobs to job-posting-service before /api/v1/jobs', () => {
    const adminJobsIdx = routes.findIndex((r) => r.prefix === '/api/v1/admin/jobs');
    const jobsIdx = routes.findIndex((r) => r.prefix === '/api/v1/jobs');

    expect(adminJobsIdx).toBeGreaterThanOrEqual(0);
    expect(routes[adminJobsIdx].target).toBe(services.jobs);
    if (jobsIdx !== -1) {
      expect(adminJobsIdx).toBeLessThan(jobsIdx);
    }
  });

  test.each([
    '/api/v1/cv-templates',
    '/api/v1/cv-documents',
    '/api/v1/cv-documents/507f1f77bcf86cd799439011',
    '/api/v1/cv-documents/507f1f77bcf86cd799439011/assets/avatar',
    '/api/v1/cv-documents/507f1f77bcf86cd799439011/media/avatar_1',
  ])('routes %s to profile-service', (path) => {
    const route = routes.find((r) => path === r.prefix || path.startsWith(`${r.prefix}/`));
    expect(route).toBeDefined();
    expect(route.target).toBe(services.profile);
  });

  test.each([
    '/api/v1/conversations',
    '/api/v1/conversations/unread-count',
    '/api/v1/conversations/bulk-messages',
    '/api/v1/conversations/0193c1a0-0000-7000-8000-000000000001/messages',
    '/api/v1/conversations/0193c1a0-0000-7000-8000-000000000001/report',
  ])('routes %s to chat-service', (path) => {
    const route = routes.find((r) => path === r.prefix || path.startsWith(`${r.prefix}/`));
    expect(route).toBeDefined();
    expect(route.target).toBe(services.chat);
  });

  test.each([
    '/api/v1/blog/posts',
    '/api/v1/blog/posts/chuan-bi-phong-van',
    '/api/v1/blog/categories',
    '/api/v1/admin/blog/posts/post-id/publish',
    '/api/v1/admin/blog/categories',
    '/api/v1/admin/blog/media',
  ])('routes %s to blog-service', (path) => {
    const route = routes.find((r) => path === r.prefix || path.startsWith(`${r.prefix}/`));
    expect(route?.target).toBe(services.blog);
  });
});
