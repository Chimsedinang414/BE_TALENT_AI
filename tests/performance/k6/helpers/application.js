/**
 * @file application.js
 * @description Helper functions for job applications, CV downloading, and SHA-256 integrity verification.
 *              Used by scenarios in 02-cv-apply/ (PERF-CV-001 through PERF-CV-010).
 *
 * Usage:
 *   import { submitApplication, fetchAvailableJobs, computeSha256, downloadFile } from '../../helpers/application.js';
 */

import http from 'k6/http';
import { check } from 'k6';
import crypto from 'k6/crypto';
import { getBearerHeaders } from './auth.js';

/**
 * Submits a job application with an attached CV.
 * Endpoint: POST /api/v1/applications
 *
 * @param {string} baseUrl
 * @param {string} token
 * @param {string} jobId
 * @param {string} resumeId
 * @param {string} [coverLetter]
 * @returns {{ applicationId: string|null, response: object, status: number, isSuccess: boolean, isAlreadyApplied: boolean }}
 */
export function submitApplication(baseUrl, token, jobId, resumeId, coverLetter = 'Application submitted via k6 perf test') {
  const url = `${baseUrl}/api/v1/applications`;
  const payload = JSON.stringify({
    jobId,
    resumeId,
    coverLetter,
  });

  const params = {
    headers: getBearerHeaders(token),
    tags: { endpoint: 'application_submit' },
    timeout: '30s',
    responseCallback: http.expectedStatuses(201, 409, 429),
  };

  const response = http.post(url, payload, params);
  const status = response.status;
  const isSuccess = status === 201;

  let isAlreadyApplied = false;
  let applicationId = null;

  if (status === 409) {
    try {
      const body = JSON.parse(response.body);
      const code = body.error ? body.error.code : body.code;
      if (code === 'ALREADY_APPLIED') {
        isAlreadyApplied = true;
      }
    } catch (_) {
      isAlreadyApplied = response.body.includes('ALREADY_APPLIED');
    }
  }

  if (isSuccess) {
    try {
      const body = JSON.parse(response.body);
      if (body && body.data) {
        applicationId = body.data.id || null;
      }
    } catch (_) {}
  }

  return { applicationId, response, status, isSuccess, isAlreadyApplied };
}

/**
 * Fetches available jobs from the job-posting service.
 * Used during setup() or per-iteration to select valid active jobs for applying.
 *
 * @param {string} baseUrl
 * @param {string} [token]
 * @param {number} [limit=10]
 * @returns {Array<string>} Array of job IDs
 */
export function fetchAvailableJobs(baseUrl, token = null, limit = 10) {
  const url = `${baseUrl}/api/v1/jobs?page=0&size=${limit}`;
  const headers = token ? getBearerHeaders(token) : { 'Accept': 'application/json' };

  const res = http.get(url, { headers, timeout: '15s' });
  const jobIds = [];

  if (res.status === 200) {
    try {
      const body = JSON.parse(res.body);
      const items = (body.data && (body.data.items || body.data.content)) || [];
      for (const item of items) {
        const id = item.id || item.jobPostId;
        if (id) {
          jobIds.push(String(id));
        }
      }
    } catch (_) {}
  }

  return jobIds;
}

/**
 * Retrieves download URL info for an application's resume copy.
 * Endpoint: GET /api/v1/applications/{applicationId}/resume
 *
 * @param {string} baseUrl
 * @param {string} token
 * @param {string} applicationId
 * @returns {{ downloadUrl: string|null, response: object }}
 */
export function getApplicationResumeDownload(baseUrl, token, applicationId) {
  const url = `${baseUrl}/api/v1/applications/${applicationId}/resume`;
  const params = {
    headers: getBearerHeaders(token),
    tags: { endpoint: 'application_resume_download_info' },
    timeout: '20s',
  };

  const response = http.get(url, params);
  let downloadUrl = null;

  if (response.status === 200) {
    try {
      const body = JSON.parse(response.body);
      if (body && body.data && body.data.url) {
        downloadUrl = body.data.url;
      }
    } catch (_) {}
  }

  return { downloadUrl, response };
}

/**
 * Downloads a file binary directly from the target URL (Cloudinary or API storage).
 *
 * @param {string} url
 * @param {string} [token] - Optional auth token if URL is a protected backend endpoint
 * @returns {{ body: ArrayBuffer|string, sizeBytes: number, response: object }}
 */
export function downloadFile(url, token = null) {
  const headers = { 'Accept': '*/*' };
  if (token && !url.includes('cloudinary.com') && !url.includes('res.cloudinary.com')) {
    headers['Authorization'] = `Bearer ${token}`;
  }

  const response = http.get(url, {
    headers,
    timeout: '45s',
    tags: { endpoint: 'file_download' },
    responseType: 'binary',
  });

  const sizeBytes = response.body ? (response.body.byteLength || response.body.length || 0) : 0;
  return { body: response.body, sizeBytes, response };
}

/**
 * Computes SHA-256 hex checksum of given data using k6 built-in crypto module.
 *
 * @param {ArrayBuffer|Uint8Array|string} data
 * @returns {string} Hex string (64 characters)
 */
export function computeSha256(data) {
  return crypto.sha256(data, 'hex');
}

/**
 * Lấy chi tiết CV qua backend profile-service (GET /api/v1/cvs/{id}).
 * Đo đạc trực tiếp hiệu năng backend Spring Boot + MongoDB và kiểm tra quyền truy cập của HR / Candidate.
 *
 * @param {string} baseUrl
 * @param {string} token
 * @param {string} cvId
 * @returns {{ cvData: object|null, response: object }}
 */
export function getCvDetail(baseUrl, token, cvId) {
  const url = `${baseUrl}/api/v1/cvs/${cvId}`;
  const params = {
    headers: getBearerHeaders(token),
    tags: { endpoint: 'cv_detail_backend' },
    timeout: '25s',
    responseCallback: http.expectedStatuses(200, 403, 404),
  };

  const response = http.get(url, params);
  let cvData = null;
  if (response.status === 200) {
    try {
      const body = JSON.parse(response.body);
      cvData = (body && body.data) || null;
    } catch (_) {}
  }
  return { cvData, response };
}

/**
 * Nhà tuyển dụng xem danh sách hồ sơ ứng tuyển của một tin đăng qua backend (GET /api/v1/recruiter/jobs/{id}/applications).
 * Đo đạc trực tiếp áp lực truy vấn PostgreSQL của application-service, phát hiện table lock khi có nhiều đơn nộp.
 *
 * @param {string} baseUrl
 * @param {string} hrToken
 * @param {string} jobId
 * @param {number} [page=0]
 * @param {number} [size=20]
 * @returns {object} k6 response
 */
export function getRecruiterJobApplications(baseUrl, hrToken, jobId, page = 0, size = 20) {
  const url = `${baseUrl}/api/v1/recruiter/jobs/${jobId}/applications?page=${page}&size=${size}`;
  const params = {
    headers: getBearerHeaders(hrToken),
    tags: { endpoint: 'recruiter_applications_backend' },
    timeout: '25s',
    responseCallback: http.expectedStatuses(200, 403, 404),
  };
  return http.get(url, params);
}


