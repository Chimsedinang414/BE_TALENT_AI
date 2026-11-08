/**
 * @file cv-upload.js
 * @description Helper function for uploading CV files via multipart/form-data.
 *              Used by all CV processing test scenarios (K6-CV-01 through K6-CV-10).
 *
 * Usage:
 *   import { uploadCv } from '../../helpers/cv-upload.js';
 *   const { cvId, response } = uploadCv(baseUrl, token, fileBytes, 'resume.pdf', 'application/pdf');
 */

import http from 'k6/http';
import { check } from 'k6';

/**
 * Uploads a CV file to the API using multipart/form-data.
 *
 * @param {string} baseUrl     - Base URL of the API Gateway (e.g. http://localhost:3000)
 * @param {string} token       - Bearer access token for authentication
 * @param {ArrayBuffer|string} fileBytes - File content as bytes or string
 * @param {string} filename    - Name of the file (e.g. 'resume.pdf')
 * @param {string} contentType - MIME type of the file ('application/pdf' | 'application/vnd.openxmlformats-officedocument.wordprocessingml.document')
 * @returns {{ cvId: string|null, response: object }} - Extracted CV ID and raw k6 response
 */
export function uploadCv(baseUrl, token, fileBytes, filename, contentType) {
  const url = `${baseUrl}/api/v1/cvs`;

  // Build multipart form data with http.file()
  const formData = {
    file: http.file(fileBytes, filename, contentType),
  };

  const params = {
    headers: {
      Authorization: `Bearer ${token}`,
      // NOTE: Do NOT set Content-Type here — k6 sets it automatically with the
      // correct boundary when using FormData / http.file().
      Accept: 'application/json',
      'X-Test-Source': 'k6-performance-test',
    },
    tags: { endpoint: 'cv_upload' },
    timeout: '30s',
  };

  const response = http.post(url, formData, params);

  // Validate response
  const uploadOk = check(response, {
    'CV upload: status is 201 Created': (r) => r.status === 201,
    'CV upload: response has data.id': (r) => {
      try {
        const body = JSON.parse(r.body);
        return body && body.data && typeof body.data.id !== 'undefined';
      } catch (_) {
        return false;
      }
    },
  });

  // Extract CV ID from response
  let cvId = null;
  if (uploadOk) {
    try {
      const body = JSON.parse(response.body);
      cvId = body.data.id;
    } catch (_) {
      // cvId remains null — caller should check
    }
  }

  return { cvId, response };
}

/**
 * Creates a small synthetic PDF-like byte string suitable for upload testing.
 * This is NOT a valid PDF but has the correct MIME type for API validation.
 * Size is approximately the given targetBytes.
 *
 * @param {number} targetBytes - Approximate file size in bytes (default: 1024 = 1KB)
 * @param {string|number} seed - Seed value embedded in content for uniqueness (e.g. VU ID)
 * @returns {string} - Byte string content
 */
export function makeSyntheticPdfBytes(targetBytes, seed) {
  targetBytes = targetBytes || 1024;
  seed = seed !== undefined ? seed : 0;

  // Minimal PDF header to pass basic MIME detection
  const header = `%PDF-1.4\n%TalentAI-PerfTest\n% seed=${seed} size=${targetBytes}\n`;

  // Fill body content with repeated Lorem Ipsum-style text until target size
  const fillUnit =
    'BT /F1 12 Tf 72 720 Td (TalentAI Performance Test CV - Candidate Name: John Doe ' +
    '- Skills: Java Spring Boot React PostgreSQL Docker Kubernetes - Experience: 5 years) Tj ET\n';

  let body = '';
  while (header.length + body.length < targetBytes - 10) {
    body += fillUnit;
  }

  // Minimal PDF trailer
  const trailer = '\n%%EOF\n';

  return header + body + trailer;
}

/**
 * Creates a large synthetic file buffer of approximately the specified size.
 * Uses repeated byte patterns to avoid compression while keeping memory reasonable.
 *
 * @param {number} targetBytes  - Approximate target size in bytes
 * @param {string|number} seed  - Seed for unique content per VU
 * @returns {Uint8Array}
 */
export function makeLargeSyntheticBytes(targetBytes, seed) {
  seed = seed !== undefined ? String(seed) : '0';

  // Build a base chunk string large enough to work with
  const chunkTemplate =
    `%PDF-1.4\n% TalentAI perf-test seed=${seed}\n` +
    'The quick brown fox jumps over the lazy dog. '.repeat(50) +
    'Java Spring Boot Microservices REST API PostgreSQL Redis Kafka Docker Kubernetes. '.repeat(30) +
    '\n';

  // Repeat until we reach target size
  let content = '';
  while (content.length < targetBytes) {
    content += chunkTemplate;
  }

  // Convert to Uint8Array (k6 accepts this for http.file)
  const bytes = new Uint8Array(targetBytes);
  for (let i = 0; i < targetBytes; i++) {
    bytes[i] = content.charCodeAt(i % content.length) & 0xff;
  }
  return bytes;
}
