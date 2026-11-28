/**
 * @file qs-04-webhook-idempotency-latency.js
 * @description QS-04: Webhook trùng 3 lần — ghi nhận đúng 1 giao dịch, phản hồi < 200ms.
 *
 * Chạy:
 *   k6 run --env BASE_URL=http://localhost:3000 --env MOMO_ACCESS_KEY=... --env MOMO_SECRET_KEY=... \
 *     tests/performance/k6/scenarios/03-quality-scenarios/qs-04-webhook-idempotency-latency.js
 */

import http from 'k6/http';
import crypto from 'k6/crypto';
import { check } from 'k6';
import { Trend } from 'k6/metrics';
import { BASE_URL, RECRUITER_EMAIL, RECRUITER_PASSWORD } from '../../config/env.js';
import { ensureUserAndGetToken, getBearerHeaders } from '../../helpers/auth.js';

const MOMO_ACCESS_KEY = __ENV.MOMO_ACCESS_KEY || 'MOMO_TEST_ACCESS_KEY';
const MOMO_SECRET_KEY = __ENV.MOMO_SECRET_KEY || 'MOMO_TEST_SECRET_KEY';
const PLAN_CODE = __ENV.PLAN_CODE || 'BASIC';
const ORDER_AMOUNT = parseInt(__ENV.ORDER_AMOUNT || '499000', 10);

const webhookLatency = new Trend('qs04_webhook_duration_ms', true);

export const options = {
  vus: 1,
  iterations: 1,
  thresholds: {
    qs04_webhook_duration_ms: ['max<200', 'p(95)<200'], // Tất cả 3 lần phản hồi < 200ms
    checks: ['rate==1.0'],
  },
};

function buildMomoSignature(payload) {
  const raw =
    `accessKey=${MOMO_ACCESS_KEY}` +
    `&amount=${payload.amount}` +
    `&extraData=${payload.extraData}` +
    `&message=${payload.message}` +
    `&orderId=${payload.orderId}` +
    `&orderInfo=${payload.orderInfo}` +
    `&orderType=${payload.orderType}` +
    `&partnerCode=${payload.partnerCode}` +
    `&payType=${payload.payType}` +
    `&requestId=${payload.requestId}` +
    `&responseTime=${payload.responseTime}` +
    `&resultCode=${payload.resultCode}` +
    `&transId=${payload.transId}`;
  return crypto.hmac('sha256', MOMO_SECRET_KEY, raw, 'hex');
}

export default function () {
  const token = ensureUserAndGetToken(BASE_URL, RECRUITER_EMAIL, RECRUITER_PASSWORD, 'QS04 Recruiter', 'RECRUITER');
  if (!token) {
    check(false, { 'QS-04 Setup: Đăng nhập recruiter thành công': () => false });
    return;
  }

  // 1. Tạo đơn hàng mới
  const orderRes = http.post(
    `${BASE_URL}/api/v1/orders`,
    JSON.stringify({
      itemType: 'SUBSCRIPTION',
      itemId: PLAN_CODE,
      paymentMethod: 'MOMO',
      returnUrl: 'https://talentai.vn/recruiter/billing/success',
      cancelUrl: 'https://talentai.vn/recruiter/billing/cancel',
    }),
    {
      headers: {
        ...getBearerHeaders(token),
        'Idempotency-Key': `qs04-${Date.now()}`,
      },
      timeout: '10s',
    }
  );

  let orderId = null;
  let orderCode = null;
  let amount = ORDER_AMOUNT;
  if (orderRes.status === 201) {
    try {
      const body = JSON.parse(orderRes.body);
      orderId = body.orderId || body.id || body.data?.orderId || body.data?.id;
      orderCode = body.orderCode || body.data?.orderCode;
      amount = body.amount || body.data?.amount || ORDER_AMOUNT;
    } catch (_) {}
  }

  check(orderRes, {
    'QS-04 Setup: Tạo order thành công (201)': (r) => r.status === 201 && Boolean(orderId) && Boolean(orderCode),
  });
  if (!orderId || !orderCode) return;

  // 2. Tạo payload webhook MoMo hợp lệ và gửi TRÙNG 3 LẦN
  const payload = {
    partnerCode: 'MOMO',
    orderId: String(orderCode),
    requestId: `REQ-${orderCode}`,
    amount: Number(amount),
    orderInfo: `Thanh toan goi ${PLAN_CODE}`,
    orderType: 'momo_wallet',
    transId: Date.now(),
    resultCode: 0,
    message: 'Successful.',
    payType: 'qr',
    responseTime: Date.now(),
    extraData: '',
  };
  payload.signature = buildMomoSignature(payload);

  const rawJson = JSON.stringify(payload);
  for (let attempt = 1; attempt <= 3; attempt++) {
    const whRes = http.post(`${BASE_URL}/api/v1/webhooks/momo`, rawJson, {
      headers: { 'Content-Type': 'application/json' },
      tags: { scenario: 'qs04_webhook', attempt: String(attempt) },
      timeout: '5s',
    });
    webhookLatency.add(whRes.timings.duration);

    check(whRes, {
      [`QS-04 Webhook lần ${attempt}: HTTP 200`]: (r) => r.status === 200,
      [`QS-04 Webhook lần ${attempt}: Phản hồi < 200ms`]: (r) => r.timings.duration < 200,
    });
  }

  // 3. Kiểm tra lịch sử giao dịch của đơn hàng -> chỉ có đúng 1 giao dịch thành công
  const txRes = http.get(`${BASE_URL}/api/v1/orders/${orderId}/transactions`, {
    headers: getBearerHeaders(token),
    timeout: '5s',
  });

  let txCount = -1;
  try {
    const txBody = JSON.parse(txRes.body);
    const list = Array.isArray(txBody) ? txBody : (txBody.data || txBody.items || []);
    txCount = list.filter((t) => t.status === 'SUCCESS' || t.type === 'PAYMENT').length || list.length;
  } catch (_) {}

  check(txRes, {
    'QS-04 Verify: Lấy danh sách giao dịch thành công (200)': (r) => r.status === 200,
    'QS-04 Verify: Ghi nhận đúng 1 giao dịch duy nhất sau 3 webhook trùng': () => txCount === 1,
  });
}
