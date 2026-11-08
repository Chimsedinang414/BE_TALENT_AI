/**
 * @file polling.js
 * @description Helper function for polling async analysis task results.
 *              Used by CV processing and AI matching test scenarios.
 *
 * The TalentAI AI pipeline is asynchronous:
 *   1. POST /api/v1/cvs/{id}/analysis  -> 202 Accepted { data: { taskId, status: "pending" } }
 *   2. GET  /api/v1/analysis-tasks/{taskId} -> poll until status = "completed" | "failed"
 *
 * Usage:
 *   import { pollTaskResult } from '../../helpers/polling.js';
 *   const { success, finalStatus, result, totalWaitMs } = pollTaskResult(
 *     baseUrl, token, taskId, { maxWaitMs: 10000, intervalMs: 500 }
 *   );
 */

import http from 'k6/http';
import { check, sleep } from 'k6';
import { Trend } from 'k6/metrics';

/**
 * Custom k6 Trend metric: measures the total wall-clock time (ms) from
 * analysis trigger to final task completion (or timeout).
 *
 * This metric is shared across all CV scenarios and exported so individual
 * scenario files can reference it in their `thresholds` config.
 *
 * @type {Trend}
 */
export const analysisTotalDuration = new Trend('analysis_total_duration', true);

/**
 * Polls the analysis task endpoint until the task reaches a terminal status
 * ('completed' or 'failed') or the maximum wait time is exceeded.
 *
 * @param {string} baseUrl   - Base URL of the API Gateway
 * @param {string} token     - Bearer access token
 * @param {string} taskId    - Task ID returned by the analysis trigger endpoint
 * @param {object} [options] - Polling options
 * @param {number} [options.maxWaitMs=10000]        - Maximum total wait time in milliseconds
 * @param {number} [options.intervalMs=500]         - Interval between polls in milliseconds
 * @param {string} [options.expectedStatus='completed'] - Terminal status to wait for
 * @returns {{
 *   success: boolean,
 *   finalStatus: string,
 *   result: object|null,
 *   totalWaitMs: number,
 *   response: object
 * }}
 */
export function pollTaskResult(baseUrl, token, taskId, options) {
  options = options || {};
  const maxWaitMs = options.maxWaitMs !== undefined ? options.maxWaitMs : 10000;
  const intervalMs = options.intervalMs !== undefined ? options.intervalMs : 500;
  const expectedStatus = options.expectedStatus || 'completed';
  const intervalSec = intervalMs / 1000;

  const url = `${baseUrl}/api/v1/analysis-tasks/${taskId}`;
  const params = {
    headers: {
      Authorization: `Bearer ${token}`,
      Accept: 'application/json',
      'X-Test-Source': 'k6-performance-test',
    },
    tags: { endpoint: 'analysis_poll' },
    timeout: '15s',
  };

  const startTime = Date.now();
  let finalStatus = 'pending';
  let result = null;
  let lastResponse = null;
  let success = false;
  let elapsedMs = 0;

  // Polling loop — sleep(intervalSec) between each attempt
  while (elapsedMs < maxWaitMs) {
    const pollResponse = http.get(url, params);
    lastResponse = pollResponse;

    check(pollResponse, {
      'Polling: HTTP 200': (r) => r.status === 200,
    });

    if (pollResponse.status === 200) {
      let body;
      try {
        body = JSON.parse(pollResponse.body);
      } catch (_) {
        // malformed JSON — continue polling
        sleep(intervalSec);
        elapsedMs = Date.now() - startTime;
        continue;
      }

      const taskData = body && body.data ? body.data : body;
      finalStatus = taskData.status || 'unknown';

      if (finalStatus === expectedStatus) {
        result = taskData.result || null;
        success = true;
        break;
      }

      if (finalStatus === 'failed') {
        // Terminal failure — stop polling immediately
        result = taskData.result || null;
        success = false;
        break;
      }

      // Status is still 'pending' or 'processing' — keep polling
    }

    // Wait before next poll
    sleep(intervalSec);
    elapsedMs = Date.now() - startTime;
  }

  const totalWaitMs = Date.now() - startTime;

  // Record the total analysis duration metric regardless of outcome
  analysisTotalDuration.add(totalWaitMs);

  // Validate the final outcome
  check(null, {
    [`Polling: task reached '${expectedStatus}' within ${maxWaitMs}ms`]: () => success,
    'Polling: result object present': () => result !== null,
  });

  return {
    success,
    finalStatus,
    result,
    totalWaitMs,
    response: lastResponse,
  };
}

/**
 * Triggers analysis for a CV and returns the taskId.
 *
 * @param {string} baseUrl - Base URL of the API Gateway
 * @param {string} token   - Bearer access token
 * @param {string} cvId    - CV ID returned after upload
 * @returns {{ taskId: string|null, response: object }}
 */
export function triggerCvAnalysis(baseUrl, token, cvId) {
  const url = `${baseUrl}/api/v1/cvs/${cvId}/analysis`;
  const params = {
    headers: {
      Authorization: `Bearer ${token}`,
      'Content-Type': 'application/json',
      Accept: 'application/json',
      'X-Test-Source': 'k6-performance-test',
    },
    tags: { endpoint: 'analysis_trigger' },
    timeout: '10s',
  };

  const response = http.post(url, null, params);

  const triggerOk = check(response, {
    'Analysis trigger: status is 202 Accepted': (r) => r.status === 202,
    'Analysis trigger: response has data.taskId': (r) => {
      try {
        const body = JSON.parse(r.body);
        return body && body.data && typeof body.data.taskId !== 'undefined';
      } catch (_) {
        return false;
      }
    },
  });

  let taskId = null;
  if (triggerOk) {
    try {
      const body = JSON.parse(response.body);
      taskId = body.data.taskId;
    } catch (_) {
      // taskId remains null
    }
  }

  return { taskId, response };
}
