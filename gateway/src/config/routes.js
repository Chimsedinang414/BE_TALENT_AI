'use strict';

/**
 * Gateway routing config — ánh xạ prefix path → upstream service URL.
 * Đọc từ environment variables để hỗ trợ cả local dev và Docker deployment.
 */
const services = {
  auth:    process.env.AUTH_SERVICE_URL    || 'http://localhost:3001',
  profile: process.env.PROFILE_SERVICE_URL || 'http://localhost:3002',
  company: process.env.COMPANY_SERVICE_URL || 'http://localhost:3003',
  jobs:    process.env.JOBS_SERVICE_URL    || 'http://localhost:3004',
  app:     process.env.APP_SERVICE_URL     || 'http://localhost:3005',
  ai:      process.env.AI_SERVICE_URL      || 'http://localhost:3006',
  ntf:     process.env.NTF_SERVICE_URL     || 'http://localhost:3007',
  pay:     process.env.PAY_SERVICE_URL     || 'http://localhost:3008',
  sub:     process.env.SUB_SERVICE_URL     || 'http://localhost:3009',
  chat:    process.env.CHAT_SERVICE_URL    || 'http://localhost:3010',
  blog:    process.env.BLOG_SERVICE_URL    || 'http://localhost:3011',
};

/**
 * Route table: { pathPrefix → targetServiceKey }
 * Thứ tự quan trọng — Express khớp từ trên xuống.
 */
const routes = [
  { prefix: '/api/v1/admin/users',     target: services.auth    },
  { prefix: '/api/v1/admin/companies', target: services.company },
  { prefix: '/api/v1/admin/jobs',      target: services.jobs    },
  { prefix: '/api/v1/admin/blog',        target: services.blog    },
  { prefix: '/api/v1/blog',              target: services.blog    },
  { prefix: '/api/v1/auth',              target: services.auth    },
  { prefix: '/api/v1/me',                target: services.auth    },
  { prefix: '/api/v1/candidate/interviews', target: services.app    },
  { prefix: '/api/v1/candidate',         target: services.profile },
  { prefix: '/api/v1/cvs',               target: services.profile },
  { prefix: '/api/v1/cv-templates',      target: services.profile },
  { prefix: '/api/v1/cv-documents',      target: services.profile },
  { prefix: '/api/v1/recruiter/company', target: services.company },
  { prefix: '/api/v1/companies',         target: services.company },
  { prefix: '/api/v1/industries',        target: services.company },
  { prefix: '/api/v1/locations',         target: services.company },
  { prefix: '/api/v1/tax-lookup',        target: services.company },
  { prefix: '/api/v1/reports',           target: services.company },
  { prefix: '/api/v1/admin/documents',   target: services.company },
  { prefix: '/api/v1/admin/industries',  target: services.company },
  { prefix: '/api/v1/admin/locations',   target: services.company },
  { prefix: '/api/v1/admin/reports',     target: services.company },
  { prefix: '/api/v1/admin/audit-logs',  target: services.company },
  { prefix: '/api/v1/admin/orders',      target: services.pay     },
  { prefix: '/api/v1/job-categories',    target: services.jobs    },
  { prefix: '/api/v1/admin/job-categories', target: services.jobs  },
  { prefix: '/api/v1/skills',            target: services.jobs    },
  { prefix: '/api/v1/job-locations',     target: services.jobs    },
  { prefix: '/api/v1/recruiter/jobs',    target: services.jobs    },
  { prefix: '/api/v1/jobs',              target: services.jobs    },
  { prefix: '/api/v1/saved-jobs',        target: services.jobs    },
  { prefix: '/api/v1/applications',      target: services.app     },
  { prefix: '/api/v1/recruiter',         target: services.app     },
  { prefix: '/api/v1/analysis-tasks',    target: services.ai      },
  { prefix: '/api/v1/matching',          target: services.ai      },
  { prefix: '/api/v1/recommendations',   target: services.ai      },
  { prefix: '/api/v1/notifications',     target: services.ntf     },
  { prefix: '/api/v1/conversations',     target: services.chat    },
  { prefix: '/api/v1/payments',          target: services.pay     },
  { prefix: '/api/v1/orders',            target: services.pay     },
  { prefix: '/api/v1/webhooks',          target: services.pay     },
  { prefix: '/api/v1/subscriptions',     target: services.sub     },
  { prefix: '/api/v1/plans',             target: services.sub     },
];

module.exports = { services, routes };

