/**
 * @file qs-02-high-concurrency-search-ai.js
 * @description QS-02: 2.000 user đồng thời — search < 2s (đỉnh < 3s), AI khởi tạo < 500ms.
 *
 * Chạy:
 *   k6 run --env BASE_URL=https://staging.talentai.vn tests/performance/k6/scenarios/03-quality-scenarios/qs-02-high-concurrency-search-ai.js
 * Có thể override đỉnh VU qua --env PEAK_VUS=2000 (hoặc test smoke với --env PEAK_VUS=100).
 */

import http from 'k6/http';
import { check, sleep } from 'k6';
import { Trend } from 'k6/metrics';
import { BASE_URL, getCandidateCredentials } from '../../config/env.js';
import { ensureUserAndGetToken, getBearerHeaders } from '../../helpers/auth.js';
import { fetchAvailableJobs } from '../../helpers/application.js';
import { uploadSyntheticCv } from '../../helpers/cv-upload.js';

const PEAK_VUS = parseInt(__ENV.PEAK_VUS || '2000', 10);
const AI_INIT_ENDPOINT = __ENV.AI_INIT_ENDPOINT || '/api/v1/matching/previews';

const searchDuration = new Trend('qs02_search_duration_ms', true);
const aiInitDuration = new Trend('qs02_ai_init_duration_ms', true);

const KEYWORDS = ['Java', 'Spring Boot', 'React', 'Backend', 'Python', 'DevOps', 'Node.js', 'QA'];

export const options = {
  scenarios: {
    concurrent_2000_users: {
      executor: 'ramping-vus',
      startVUs: 0,
      stages: [
        { duration: '1m', target: Math.floor(PEAK_VUS * 0.25) },
        { duration: '2m', target: Math.floor(PEAK_VUS * 0.75) },
        { duration: '3m', target: PEAK_VUS },
        { duration: '2m', target: PEAK_VUS },
        { duration: '1m', target: 0 },
      ],
      gracefulRampDown: '30s',
    },
  },
  thresholds: {
    qs02_search_duration_ms: ['p(95)<2000', 'p(99)<3000'], // Search < 2s, đỉnh < 3s
    qs02_ai_init_duration_ms: ['p(95)<500'],              // AI khởi tạo < 500ms
    http_req_failed: ['rate<0.01'],
  },
};

export function setup() {
  const creds = getCandidateCredentials(1);
  const token = ensureUserAndGetToken(BASE_URL, creds.email, creds.password, creds.displayName, 'CANDIDATE');
  const jobs = fetchAvailableJobs(BASE_URL, token, 20);
  const uploaded = token ? uploadSyntheticCv(BASE_URL, token, 'small') : null;

  return {
    token,
    jobId: jobs.length > 0 ? jobs[0] : null,
    cvId: uploaded ? uploaded.resumeId : null,
  };
}

export default function (data) {
  // 80% traffic tìm kiếm việc làm, 20% traffic khởi tạo AI matching
  if (__ITER % 5 !== 0) {
    const kw = KEYWORDS[(__VU + __ITER) % KEYWORDS.length];
    const searchRes = http.get(`${BASE_URL}/api/v1/jobs?keyword=${encodeURIComponent(kw)}&page=0&size=20`, {
      headers: { Accept: 'application/json' },
      tags: { scenario: 'qs02_search' },
      timeout: '10s',
    });
    searchDuration.add(searchRes.timings.duration);

    check(searchRes, {
      'QS-02 Search: status 200': (r) => r.status === 200,
      'QS-02 Search: < 3000ms': (r) => r.timings.duration < 3000,
    });
  } else if (data.token && data.jobId && data.cvId) {
    const aiRes = http.post(
      `${BASE_URL}${AI_INIT_ENDPOINT}`,
      JSON.stringify({ cvId: data.cvId, jobId: data.jobId }),
      {
        headers: getBearerHeaders(data.token),
        tags: { scenario: 'qs02_ai_init' },
        timeout: '5s',
        responseCallback: http.expectedStatuses(200, 202),
      }
    );
    aiInitDuration.add(aiRes.timings.duration);

    check(aiRes, {
      'QS-02 AI Init: status 200/202': (r) => r.status === 200 || r.status === 202,
      'QS-02 AI Init: < 500ms': (r) => r.timings.duration < 500,
    });
  }

  sleep(0.5);
}
