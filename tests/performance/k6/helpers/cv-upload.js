/**
 * @file cv-upload.js
 * @description Helper functions for generating synthetic CVs and uploading them
 *              via multipart/form-data. Used by both cv-processing and cv-apply scenarios.
 *
 * Usage:
 *   import { uploadCv, makeSyntheticPdfBytes, makeSyntheticDocxBytes } from '../../helpers/cv-upload.js';
 */

import http from 'k6/http';
import { check } from 'k6';

/**
 * Uploads a CV file to POST /api/v1/cvs using multipart/form-data.
 *
 * @param {string} baseUrl     - Base URL of the API Gateway
 * @param {string} token       - Bearer access token
 * @param {ArrayBuffer|Uint8Array|string} fileBytes - File binary content
 * @param {string} filename    - Name of the file (e.g. 'resume.pdf')
 * @param {string} contentType - MIME type ('application/pdf' | 'application/vnd.openxmlformats-officedocument.wordprocessingml.document')
 * @returns {{ cvId: string|null, fileUrl: string|null, response: object }}
 */
export function uploadCv(baseUrl, token, fileBytes, filename = 'resume.pdf', contentType = 'application/pdf') {
  const url = `${baseUrl}/api/v1/cvs`;

  // Chuẩn hóa dữ liệu tệp cho k6 http.file:
  // Nếu là Uint8Array, lấy underlying ArrayBuffer. Nếu là string hoặc ArrayBuffer thì giữ nguyên.
  let filePayload = fileBytes;
  if (typeof fileBytes !== 'string') {
    if (fileBytes && fileBytes.buffer instanceof ArrayBuffer) {
      filePayload = fileBytes.buffer;
    }
  }

  let fileObj;
  try {
    fileObj = http.file(filePayload, filename, contentType);
  } catch (err) {
    console.error(`[uploadCv] Error constructing http.file: ${err}`);
    return { cvId: null, fileUrl: null, response: { status: 0, body: String(err) } };
  }

  const formData = {
    file: fileObj,
  };

  const params = {
    headers: {
      Authorization: `Bearer ${token}`,
      Accept: 'application/json',
      'X-Test-Source': 'k6-performance-test',
    },
    tags: { endpoint: 'cv_upload' },
    timeout: '45s',
    responseCallback: http.expectedStatuses(200, 201, 429),
  };

  let response;
  try {
    response = http.post(url, formData, params);
  } catch (err) {
    console.error(`[uploadCv] Error posting CV to ${url}: ${err}`);
    return { cvId: null, fileUrl: null, response: { status: 0, body: String(err) } };
  }

  if (response.status !== 201) {
    console.error(`[uploadCv FAILED] HTTP ${response.status} from ${url} | body=${(response.body || '').slice(0, 300)}`);
  }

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

  let cvId = null;
  let fileUrl = null;
  if (uploadOk) {
    try {
      const body = JSON.parse(response.body);
      cvId = body.data.id;
      fileUrl = body.data.fileUrl || body.data.file_url || null;
    } catch (_) {}
  }

  return { cvId, fileUrl, response };
}

/**
 * Creates a synthetic PDF byte string of specified size.
 * Tối ưu hóa hiệu năng cao bằng String.repeat() và slice() — O(N) tức thì,
 * triệt tiêu hoàn toàn nghẽn CPU do lặp nối chuỗi bình phương O(N^2).
 *
 * @param {number} targetBytes - Approximate file size in bytes
 * @param {string|number} seed - Unique seed for VU/iteration
 * @returns {string}
 */
export function makeSyntheticPdfBytes(targetBytes = 1024, seed = 0) {
  const header = `%PDF-1.4\n%TalentAI-PerfTest\n% seed=${seed} size=${targetBytes}\n`;
  const trailer = '\n%%EOF\n';
  const fillUnit =
    'BT /F1 12 Tf 72 720 Td (TalentAI Performance Test CV - Candidate Name: John Doe ' +
    '- Skills: Java Spring Boot React PostgreSQL Docker Kubernetes - Experience: 5 years) Tj ET\n';
  const bodyLen = Math.max(0, targetBytes - header.length - trailer.length);
  const body = fillUnit.repeat(Math.ceil(bodyLen / fillUnit.length)).slice(0, bodyLen);
  return header + body + trailer;
}

/**
 * Creates a large synthetic PDF byte string of approximately the specified size.
 * Tối ưu hóa bằng String.repeat() O(N) và trả về string tương thích 100% với k6 http.file.
 *
 * @param {number} targetBytes - Approximate target size in bytes (e.g. 4.8MB = 4800 * 1024)
 * @param {string|number} seed - Seed for unique content
 * @returns {string}
 */
export function makeLargeSyntheticBytes(targetBytes, seed = 0) {
  return makeSyntheticPdfBytes(targetBytes, seed);
}

/**
 * Creates a synthetic DOCX string of specified size.
 * Mimics OpenXML / ZIP binary signature (PK\x03\x04).
 * Tối ưu hóa bằng String.repeat() O(N).
 *
 * @param {number} targetBytes - File size in bytes (e.g. 4MB = 4 * 1024 * 1024)
 * @param {string|number} seed - Seed for unique content
 * @returns {string}
 */
export function makeSyntheticDocxBytes(targetBytes, seed = 0) {
  const zipHeader = `PK\x03\x04\x14\x00\x06\x00\x08\x00\x00\x00!\x00[Content_Types].xml\n<!-- TalentAI DOCX seed=${seed} size=${targetBytes} -->\n`;
  const trailer = '\n<!-- End DOCX -->\n';
  const chunk = 'TalentAI synthetic DOCX CV candidate profile experience skills education. '.repeat(20) + '\n';
  const bodyLen = Math.max(0, targetBytes - zipHeader.length - trailer.length);
  const body = chunk.repeat(Math.ceil(bodyLen / chunk.length)).slice(0, bodyLen);
  return zipHeader + body + trailer;
}
