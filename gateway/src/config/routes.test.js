'use strict';

const { routes, services } = require('./routes');

describe('Gateway route ordering', () => {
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
});
