/**
 * @file qs-03-bruteforce-and-presigned-cv.js
 * @description QS-03: Brute-force đăng nhập bị khóa; CV chỉ truy cập qua Presigned URL 300s.
 *
 * Chạy:
 *   k6 run --env BASE_URL=http://localhost:3000 tests/performance/k6/scenarios/03-quality-scenarios/qs-03-bruteforce-and-presigned-cv.js
 */

import http from 'k6/http';
import { check } from 'k6';
import { BASE_URL, AUTH_PASSWORD } from '../../config/env.js';
import { ensureUserAndGetToken, getBearerHeaders } from '../../helpers/auth.js';
import { uploadSyntheticCv } from '../../helpers/cv-upload.js';

const BRUTE_FORCE_ATTEMPTS = parseInt(__ENV.BRUTE_FORCE_ATTEMPTS || '10', 10);

export const options = {
  vus: 1,
  iterations: 1,
  thresholds: {
    checks: ['rate==1.0'],
  },
};

export default function () {
  // ── Phần 1: Kiểm thử chống Brute-Force ───────────────────────────────────
  const targetEmail = `qs03-bruteforce-${Date.now()}@talentai.vn`;
  const validToken = ensureUserAndGetToken(BASE_URL, targetEmail, AUTH_PASSWORD, 'QS03 User', 'CANDIDATE');
  check(validToken, { 'QS-03 Setup: tạo user test thành công': (t) => Boolean(t) });

  let lockedOrRateLimited = false;
  for (let i = 1; i <= BRUTE_FORCE_ATTEMPTS; i++) {
    const failRes = http.post(
      `${BASE_URL}/api/v1/auth/login`,
      JSON.stringify({ email: targetEmail, password: `WrongPass#${i}!` }),
      {
        headers: { 'Content-Type': 'application/json' },
        responseCallback: http.expectedStatuses(401, 403, 423, 429),
      }
    );

    if (failRes.status === 423 || failRes.status === 429 || (failRes.status === 403 && failRes.body.includes('ACCOUNT_LOCKED'))) {
      lockedOrRateLimited = true;
      break;
    }
  }

  check(lockedOrRateLimited, {
    'QS-03 Brute-force: Bị khóa hoặc chặn sau nhiều lần sai mật khẩu (423/429/ACCOUNT_LOCKED)': (v) => v === true,
  });

  // Thử đăng nhập lại bằng mật khẩu ĐÚNG ngay sau khi bị brute-force -> phải tiếp tục bị từ chối
  const postLockRes = http.post(
    `${BASE_URL}/api/v1/auth/login`,
    JSON.stringify({ email: targetEmail, password: AUTH_PASSWORD }),
    {
      headers: { 'Content-Type': 'application/json' },
      responseCallback: http.expectedStatuses(200, 403, 423, 429),
    }
  );
  check(postLockRes, {
    'QS-03 Brute-force: Tài khoản bị khóa không thể đăng nhập ngay cả với mật khẩu đúng': (r) =>
      r.status === 403 || r.status === 423 || r.status === 429,
  });

  // ── Phần 2: Kiểm thử CV chỉ truy cập qua Presigned URL 300s ───────────────
  const cvUserEmail = `qs03-cv-${Date.now()}@talentai.vn`;
  const cvToken = ensureUserAndGetToken(BASE_URL, cvUserEmail, AUTH_PASSWORD, 'QS03 CV User', 'CANDIDATE');
  const uploaded = uploadSyntheticCv(BASE_URL, cvToken, 'small');

  check(uploaded, {
    'QS-03 CV: Upload CV thành công': (u) => Boolean(u && u.resumeId),
  });

  if (uploaded && uploaded.resumeId) {
    // 2a. Không có token -> phải bị chặn 401
    const unauthRes = http.get(`${BASE_URL}/api/v1/cvs/${uploaded.resumeId}`, {
      responseCallback: http.expectedStatuses(401, 403),
    });
    check(unauthRes, {
      'QS-03 CV: Chặn truy cập CV khi chưa đăng nhập (401/403)': (r) => r.status === 401 || r.status === 403,
    });

    // 2b. Có token -> trả về Presigned URL có chữ ký & TTL 300s
    const cvDetailRes = http.get(`${BASE_URL}/api/v1/cvs/${uploaded.resumeId}`, {
      headers: getBearerHeaders(cvToken),
    });
    let fileUrl = '';
    try {
      const parsed = JSON.parse(cvDetailRes.body);
      fileUrl = parsed.data?.fileUrl || '';
    } catch (_) {}

    const hasPresignedSignature =
      /X-Amz-Expires=300/i.test(fileUrl) ||
      /expires(_at)?=/i.test(fileUrl) ||
      /\/s--[A-Za-z0-9_-]+--\//.test(fileUrl);

    check(cvDetailRes, {
      'QS-03 CV: Lấy chi tiết CV thành công (200)': (r) => r.status === 200,
      'QS-03 CV: fileUrl là Presigned URL có chữ ký / TTL 300s': () => hasPresignedSignature,
    });

    // 2c. Truy cập URL có chữ ký ngay lập tức -> thành công (200)
    if (fileUrl.startsWith('http')) {
      const dlRes = http.get(fileUrl, { timeout: '15s' });
      check(dlRes, {
        'QS-03 CV: Tải CV qua Presigned URL trong hạn 300s thành công (200)': (r) => r.status === 200,
      });
    }
  }
}
