/**
 * TalentAI Backend — Phase 0 k6 Baseline Load Test
 *
 * Covers the 5 core flows defined in Performance Optimization Spec v2 (Section 2.1):
 *   1. login        : POST /api/v1/auth/login
 *   2. jobs         : GET  /api/v1/jobs?keyword=...&page=0&size=20
 *   3. matching     : GET  /api/v1/matching/applications/{id}
 *   4. subscription : GET  /api/v1/subscriptions/me
 *   5. apply        : POST /api/v1/applications (opt-in; requires dedicated test job/CV IDs)
 *
 * Usage:
 *   BASE_URL=http://localhost:8000 \
 *   CANDIDATE_EMAIL=... CANDIDATE_PASSWORD=... \
 *   RECRUITER_EMAIL=... RECRUITER_PASSWORD=... \
 *   MATCHING_APPLICATION_ID=... \
 *   k6 run scripts/perf/k6-baseline.js --summary-export=perf-summary.json
 *
 * Optional:
 *   SCENARIO=all|login|jobs|matching|subscription|apply (default: all)
 *   DURATION=30s
 *   VUS=10
 *   SEARCH_KEYWORD=java
 *   APPLY_JOB_ID=<uuid>
 *   APPLY_CV_ID=<uuid>
 */

import http from 'k6/http';
import { check, sleep } from 'k6';
import { Trend, Rate } from 'k6/metrics';

const BASE_URL = (__ENV.BASE_URL || 'http://localhost:8000').replace(/\/+$/, '');
const SCENARIO = (__ENV.SCENARIO || 'all').toLowerCase();
const DURATION = __ENV.DURATION || '30s';
const VUS = parseInt(__ENV.VUS || '10', 10);
const SEARCH_KEYWORD = __ENV.SEARCH_KEYWORD || 'java';

const loginDuration = new Trend('flow_login_duration', true);
const jobsDuration = new Trend('flow_jobs_duration', true);
const matchingDuration = new Trend('flow_matching_duration', true);
const subscriptionDuration = new Trend('flow_subscription_duration', true);
const applyDuration = new Trend('flow_apply_duration', true);

const loginFailRate = new Rate('flow_login_failed');
const jobsFailRate = new Rate('flow_jobs_failed');
const matchingFailRate = new Rate('flow_matching_failed');
const subscriptionFailRate = new Rate('flow_subscription_failed');
const applyFailRate = new Rate('flow_apply_failed');

function buildScenarios() {
  const all = {
    login: {
      executor: 'constant-vus',
      exec: 'runLoginFlow',
      vus: Math.min(VUS, 3), // Keep below auth rate limit (20/min/IP) during baseline
      duration: DURATION,
      tags: { flow: 'login' },
    },
    jobs: {
      executor: 'constant-vus',
      exec: 'runJobsSearchFlow',
      vus: VUS,
      duration: DURATION,
      tags: { flow: 'jobs' },
    },
    matching: {
      executor: 'constant-vus',
      exec: 'runMatchingFlow',
      vus: Math.min(VUS, 5),
      duration: DURATION,
      tags: { flow: 'matching' },
    },
    subscription: {
      executor: 'constant-vus',
      exec: 'runSubscriptionFlow',
      vus: Math.min(VUS, 5),
      duration: DURATION,
      tags: { flow: 'subscription' },
    },
    apply: {
      executor: 'per-vu-iterations',
      exec: 'runApplyFlow',
      vus: 1,
      iterations: 1,
      tags: { flow: 'apply' },
    },
  };

  if (SCENARIO !== 'all') {
    if (!all[SCENARIO]) {
      throw new Error(`Unknown SCENARIO="${SCENARIO}". Expected one of: all, login, jobs, matching, subscription, apply`);
    }
    return { [SCENARIO]: all[SCENARIO] };
  }

  // Only include apply in "all" mode when explicit test job/CV IDs are supplied
  if (!__ENV.APPLY_JOB_ID || !__ENV.APPLY_CV_ID) {
    delete all.apply;
  }
  return all;
}

export const options = {
  scenarios: buildScenarios(),
  summaryTrendStats: ['min', 'avg', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

function authenticate(email, password, label) {
  if (!email || !password) {
    console.warn(`[setup] Skipping ${label} auth: credentials not provided via env`);
    return null;
  }
  const res = http.post(
    `${BASE_URL}/api/v1/auth/login`,
    JSON.stringify({ email, password }),
    {
      headers: {
        'Content-Type': 'application/json',
        'Accept-Encoding': 'gzip',
      },
      tags: { flow: 'setup_auth' },
    },
  );
  if (res.status !== 200) {
    console.warn(`[setup] ${label} login failed with status ${res.status}`);
    return null;
  }
  try {
    const body = res.json();
    return body.accessToken || (body.data && body.data.accessToken) || body.token || null;
  } catch {
    return null;
  }
}

export function setup() {
  const recruiterToken = authenticate(
    __ENV.RECRUITER_EMAIL,
    __ENV.RECRUITER_PASSWORD,
    'recruiter',
  );
  const candidateToken = authenticate(
    __ENV.CANDIDATE_EMAIL,
    __ENV.CANDIDATE_PASSWORD,
    'candidate',
  );
  return {
    recruiterToken,
    candidateToken,
    matchingApplicationId: __ENV.MATCHING_APPLICATION_ID || null,
    applyJobId: __ENV.APPLY_JOB_ID || null,
    applyCvId: __ENV.APPLY_CV_ID || null,
  };
}

export function runLoginFlow() {
  const email = __ENV.CANDIDATE_EMAIL || __ENV.RECRUITER_EMAIL;
  const password = __ENV.CANDIDATE_PASSWORD || __ENV.RECRUITER_PASSWORD;
  if (!email || !password) {
    sleep(1);
    return;
  }

  const res = http.post(
    `${BASE_URL}/api/v1/auth/login`,
    JSON.stringify({ email, password }),
    {
      headers: {
        'Content-Type': 'application/json',
        'Accept-Encoding': 'gzip',
      },
    },
  );
  loginDuration.add(res.timings.duration);
  const ok = check(res, { 'login status 200': (r) => r.status === 200 });
  loginFailRate.add(!ok);
  sleep(3);
}

export function runJobsSearchFlow() {
  const url = `${BASE_URL}/api/v1/jobs?keyword=${encodeURIComponent(SEARCH_KEYWORD)}&page=0&size=20`;
  const res = http.get(url, {
    headers: { 'Accept-Encoding': 'gzip' },
  });
  jobsDuration.add(res.timings.duration);
  const ok = check(res, { 'jobs search status 200': (r) => r.status === 200 });
  jobsFailRate.add(!ok);
  sleep(0.5);
}

export function runMatchingFlow(data) {
  if (!data.recruiterToken || !data.matchingApplicationId) {
    sleep(1);
    return;
  }
  const url = `${BASE_URL}/api/v1/matching/applications/${encodeURIComponent(data.matchingApplicationId)}`;
  const res = http.get(url, {
    headers: {
      Authorization: `Bearer ${data.recruiterToken}`,
      'Accept-Encoding': 'gzip',
    },
  });
  matchingDuration.add(res.timings.duration);
  const ok = check(res, { 'matching result status 200': (r) => r.status === 200 });
  matchingFailRate.add(!ok);
  sleep(1);
}

export function runSubscriptionFlow(data) {
  if (!data.recruiterToken) {
    sleep(1);
    return;
  }
  const res = http.get(`${BASE_URL}/api/v1/subscriptions/me`, {
    headers: {
      Authorization: `Bearer ${data.recruiterToken}`,
      'Accept-Encoding': 'gzip',
    },
  });
  subscriptionDuration.add(res.timings.duration);
  const ok = check(res, { 'subscription status 200': (r) => r.status === 200 });
  subscriptionFailRate.add(!ok);
  sleep(0.5);
}

export function runApplyFlow(data) {
  if (!data.candidateToken || !data.applyJobId || !data.applyCvId) {
    console.warn('[apply] Skipping: requires candidateToken, APPLY_JOB_ID, and APPLY_CV_ID');
    return;
  }
  const res = http.post(
    `${BASE_URL}/api/v1/applications`,
    JSON.stringify({
      jobId: data.applyJobId,
      cvId: data.applyCvId,
      coverLetter: 'Baseline performance test application',
    }),
    {
      headers: {
        Authorization: `Bearer ${data.candidateToken}`,
        'Content-Type': 'application/json',
        'Accept-Encoding': 'gzip',
      },
    },
  );
  applyDuration.add(res.timings.duration);
  // Accept 201 Created or 409 ALREADY_APPLIED on repeat runs, but report only 201 as full success
  const ok = check(res, { 'apply status 201': (r) => r.status === 201 });
  applyFailRate.add(!ok);
}
