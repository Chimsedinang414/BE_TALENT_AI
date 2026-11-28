/**
 * @file cv-upload.js
 * @description Helper functions for generating synthetic CVs and uploading them
 *              via multipart/form-data. Used by both cv-processing and cv-apply scenarios.
 *
 * Usage:
 *   import { uploadCv, makeSyntheticPdfBytes, makeSyntheticDocxBytes } from '../../helpers/cv-upload.js';
 */

import http from 'k6/http';

// Treat upload rejections as failed requests in normal load scenarios.
// The dedicated rate-limit scenario opts into 429 as an expected response.
const uploadExpectedStatuses = http.expectedStatuses(201);
const uploadAndRateLimitExpectedStatuses = http.expectedStatuses(201, 429);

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
export function uploadCv(baseUrl, token, fileBytes, filename = 'resume.pdf', contentType = 'application/pdf', options = {}) {
  const url = `${baseUrl}/api/v1/cvs`;

  // Preserve only the selected view's bytes; its backing buffer can include unrelated bytes.
  let filePayload = fileBytes;
  if (fileBytes && ArrayBuffer.isView(fileBytes)) {
    filePayload = fileBytes.buffer.slice(fileBytes.byteOffset, fileBytes.byteOffset + fileBytes.byteLength);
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
    responseCallback: options.allowRateLimit === true
      ? uploadAndRateLimitExpectedStatuses
      : uploadExpectedStatuses,
  };

  let response;
  try {
    response = http.post(url, formData, params);
  } catch (err) {
    console.error(`[uploadCv] Error posting CV to ${url}: ${err}`);
    return { cvId: null, fileUrl: null, response: { status: 0, body: String(err) } };
  }

  const expectedRateLimit = options.allowRateLimit === true && response.status === 429;
  if (response.status !== 201 && !expectedRateLimit) {
    console.error(`[uploadCv FAILED] HTTP ${response.status} from ${url} | body=${(response.body || '').slice(0, 300)}`);
  }

  let cvId = null;
  let fileUrl = null;
  if (response.status === 201) {
    try {
      const body = JSON.parse(response.body);
      if (body && body.data && body.data.id !== undefined && body.data.id !== null) {
        cvId = body.data.id;
        fileUrl = body.data.fileUrl || body.data.file_url || null;
      } else {
        const topLevelKeys = body && typeof body === 'object' ? Object.keys(body).join(',') : '(non-object)';
        const dataKeys = body && body.data && typeof body.data === 'object'
          ? Object.keys(body.data).join(',')
          : '(missing)';
        console.error(`[uploadCv] HTTP 201 but response has no data.id; top-level keys=${topLevelKeys}; data keys=${dataKeys}`);
      }
    } catch (err) {
      console.error(`[uploadCv] HTTP 201 but response is not valid JSON: ${err}`);
    }
  }

  return { cvId, fileUrl, response };
}

/**
 * Creates a structurally valid, padded PDF string of the requested size.
 *
 * @param {number} targetBytes - Requested file size in bytes
 * @param {string|number} seed - Unique seed for VU/iteration
 * @returns {string}
 */
export function makeSyntheticPdfBytes(targetBytes = 1024, seed = 0) {
  // Keep generated documents parseable while padding inside the content stream.
  // The ASCII-only payload makes character count equal to byte count.
  const label = String(seed).replace(/[^\x20-\x7E]/g, '?').replace(/[\\()]/g, '\\$&');
  const buildPdf = (paddingLength) => {
    const content = `BT /F1 12 Tf 72 720 Td (TalentAI test CV ${label}) Tj ET\n${' '.repeat(paddingLength)}`;
    const objects = [
      '1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n',
      '2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n',
      '3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 5 0 R >> >> /Contents 4 0 R >>\nendobj\n',
      `4 0 obj\n<< /Length ${content.length} >>\nstream\n${content}\nendstream\nendobj\n`,
      '5 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n',
    ];
    let pdf = '%PDF-1.4\n';
    const offsets = [0];
    for (const object of objects) {
      offsets.push(pdf.length);
      pdf += object;
    }
    const xrefOffset = pdf.length;
    pdf += `xref\n0 ${objects.length + 1}\n0000000000 65535 f \n`;
    for (let i = 1; i < offsets.length; i += 1) {
      pdf += `${String(offsets[i]).padStart(10, '0')} 00000 n \n`;
    }
    pdf += `trailer\n<< /Size ${objects.length + 1} /Root 1 0 R >>\nstartxref\n${xrefOffset}\n%%EOF\n`;
    return pdf;
  };

  let paddingLength = 0;
  let pdf = buildPdf(paddingLength);
  for (let attempt = 0; attempt < 8 && pdf.length < targetBytes; attempt += 1) {
    paddingLength += targetBytes - pdf.length;
    pdf = buildPdf(paddingLength);
  }
  return pdf;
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
 * Creates a valid, uncompressed DOCX ZIP package of the requested size.
 *
 * @param {number} targetBytes - File size in bytes (e.g. 4MB = 4 * 1024 * 1024)
 * @param {string|number} seed - Seed for unique content
 * @returns {Uint8Array}
 */
export function makeSyntheticDocxBytes(targetBytes, seed = 0) {
  const label = String(seed).replace(/[^\x20-\x7E]/g, '?').replace(/[&<>]/g, ' ');
  const crcTable = new Uint32Array(256);
  for (let n = 0; n < 256; n += 1) {
    let value = n;
    for (let bit = 0; bit < 8; bit += 1) value = (value & 1) ? (0xEDB88320 ^ (value >>> 1)) : (value >>> 1);
    crcTable[n] = value >>> 0;
  }
  const crc32 = (bytes) => {
    let crc = 0xFFFFFFFF;
    for (let i = 0; i < bytes.length; i += 1) crc = crcTable[(crc ^ bytes[i]) & 0xFF] ^ (crc >>> 8);
    return (crc ^ 0xFFFFFFFF) >>> 0;
  };
  const ascii = (value) => {
    const bytes = new Uint8Array(value.length);
    for (let i = 0; i < value.length; i += 1) bytes[i] = value.charCodeAt(i);
    return bytes;
  };
  const write16 = (bytes, offset, value) => {
    bytes[offset] = value & 0xFF;
    bytes[offset + 1] = (value >>> 8) & 0xFF;
  };
  const write32 = (bytes, offset, value) => {
    bytes[offset] = value & 0xFF;
    bytes[offset + 1] = (value >>> 8) & 0xFF;
    bytes[offset + 2] = (value >>> 16) & 0xFF;
    bytes[offset + 3] = (value >>> 24) & 0xFF;
  };
  const buildDocx = (paddingLength) => {
    const documentXml = ascii(
      `<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body><w:p><w:r><w:t xml:space="preserve">TalentAI test CV ${label}${' '.repeat(paddingLength)}</w:t></w:r></w:p><w:sectPr/></w:body></w:document>`
    );
    const entries = [
      { name: '[Content_Types].xml', data: ascii('<?xml version="1.0" encoding="UTF-8"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>') },
      { name: '_rels/.rels', data: ascii('<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>') },
      { name: 'word/document.xml', data: documentXml },
    ];
    for (const entry of entries) {
      entry.nameBytes = ascii(entry.name);
      entry.crc = crc32(entry.data);
    }
    const localSize = entries.reduce((sum, entry) => sum + 30 + entry.nameBytes.length + entry.data.length, 0);
    const centralSize = entries.reduce((sum, entry) => sum + 46 + entry.nameBytes.length, 0);
    const output = new Uint8Array(localSize + centralSize + 22);
    let localOffset = 0;
    for (const entry of entries) {
      write32(output, localOffset, 0x04034B50);
      write16(output, localOffset + 4, 20);
      write32(output, localOffset + 14, entry.crc);
      write32(output, localOffset + 18, entry.data.length);
      write32(output, localOffset + 22, entry.data.length);
      write16(output, localOffset + 26, entry.nameBytes.length);
      output.set(entry.nameBytes, localOffset + 30);
      output.set(entry.data, localOffset + 30 + entry.nameBytes.length);
      entry.localOffset = localOffset;
      localOffset += 30 + entry.nameBytes.length + entry.data.length;
    }
    let centralOffset = localOffset;
    for (const entry of entries) {
      write32(output, centralOffset, 0x02014B50);
      write16(output, centralOffset + 4, 20);
      write16(output, centralOffset + 6, 20);
      write32(output, centralOffset + 16, entry.crc);
      write32(output, centralOffset + 20, entry.data.length);
      write32(output, centralOffset + 24, entry.data.length);
      write16(output, centralOffset + 28, entry.nameBytes.length);
      write32(output, centralOffset + 42, entry.localOffset);
      output.set(entry.nameBytes, centralOffset + 46);
      centralOffset += 46 + entry.nameBytes.length;
    }
    write32(output, centralOffset, 0x06054B50);
    write16(output, centralOffset + 8, entries.length);
    write16(output, centralOffset + 10, entries.length);
    write32(output, centralOffset + 12, centralSize);
    write32(output, centralOffset + 16, localSize);
    return output;
  };

  let docx = buildDocx(0);
  if (docx.length < targetBytes) docx = buildDocx(targetBytes - docx.length);
  return docx;
}

const SYNTHETIC_CV_SIZES = {
  small: 200 * 1024,
  medium: 1024 * 1024,
  large: 4800 * 1024,
};

/**
 * Generates and uploads a synthetic PDF CV of the given size preset.
 *
 * @param {string} baseUrl - Base URL of the API Gateway
 * @param {string} token - Bearer access token
 * @param {'small'|'medium'|'large'} size - Size preset
 * @returns {{ resumeId: string|null, cvId: string|null, fileUrl: string|null, response: object }}
 */
export function uploadSyntheticCv(baseUrl, token, size = 'small') {
  const targetBytes = SYNTHETIC_CV_SIZES[size] || SYNTHETIC_CV_SIZES.small;
  const pdfBytes = makeSyntheticPdfBytes(targetBytes, `${size}-${Date.now()}`);
  const result = uploadCv(baseUrl, token, pdfBytes, `synthetic-${size}.pdf`, 'application/pdf');
  return {
    resumeId: result.cvId,
    cvId: result.cvId,
    fileUrl: result.fileUrl,
    response: result.response,
  };
}
