'use strict';

const zlib = require('zlib');

const DEFAULT_THRESHOLD_BYTES = 1024;
const DEFAULT_COMPRESSION_LEVEL = 6;
const COMPRESSIBLE_TYPE_REGEX = /^text\/|^application\/(json|javascript|xml|x-javascript|yaml|x-yaml)|^image\/svg\+xml|\+(json|xml)\b/i;

/**
 * Determine whether the client Accept-Encoding header permits gzip (excluding gzip;q=0).
 *
 * @param {string|undefined} acceptEncoding
 * @returns {boolean}
 */
function acceptsGzip(acceptEncoding) {
  if (!acceptEncoding || typeof acceptEncoding !== 'string') {
    return false;
  }
  const tokens = acceptEncoding.toLowerCase().split(',');
  for (const rawToken of tokens) {
    const [encoding, ...params] = rawToken.trim().split(';');
    if (encoding.trim() !== 'gzip') continue;
    const qParam = params.find((p) => p.trim().startsWith('q='));
    if (!qParam) return true;
    const q = Number.parseFloat(qParam.split('=')[1]);
    return !Number.isNaN(q) && q > 0;
  }
  return false;
}

/**
 * Check whether a Content-Type header should be compressed.
 * Explicitly skips SSE (text/event-stream) and binary formats.
 *
 * @param {string|undefined} contentType
 * @returns {boolean}
 */
function isCompressibleContentType(contentType) {
  if (!contentType || typeof contentType !== 'string') {
    return false;
  }
  const mime = contentType.split(';')[0].trim().toLowerCase();
  if (!mime || mime === 'text/event-stream') {
    return false;
  }
  return COMPRESSIBLE_TYPE_REGEX.test(mime);
}

/**
 * Append Accept-Encoding to the Vary header without clobbering existing values.
 *
 * @param {import('http').ServerResponse} res
 */
function appendVaryAcceptEncoding(res) {
  const existing = res.getHeader('Vary');
  if (!existing) {
    res.setHeader('Vary', 'Accept-Encoding');
    return;
  }
  const raw = Array.isArray(existing) ? existing.join(', ') : String(existing);
  const parts = raw.split(',').map((item) => item.trim().toLowerCase());
  if (!parts.includes('accept-encoding') && !parts.includes('*')) {
    res.setHeader('Vary', `${raw}, Accept-Encoding`);
  }
}

/**
 * Convert strong ETag to weak ETag when response representation is gzip-encoded.
 *
 * @param {import('http').ServerResponse} res
 */
function weakenEtag(res) {
  const etag = res.getHeader('ETag');
  if (typeof etag === 'string' && etag.startsWith('"')) {
    res.setHeader('ETag', `W/${etag}`);
  }
}

/**
 * Evaluate response headers to decide if gzip compression is safe and allowed.
 *
 * @param {import('http').ServerResponse} res
 * @returns {boolean}
 */
function canCompressResponse(res) {
  const status = res.statusCode || 200;
  if (status < 200 || status === 204 || status === 304) {
    return false;
  }
  if (res.getHeader('Content-Encoding')) {
    return false;
  }
  const cacheControl = String(res.getHeader('Cache-Control') || '');
  if (/\bno-transform\b/i.test(cacheControl)) {
    return false;
  }
  const contentType = res.getHeader('Content-Type');
  return isCompressibleContentType(typeof contentType === 'string' ? contentType : '');
}

/**
 * Normalize an incoming write/end chunk into a Buffer.
 *
 * @param {string|Buffer|Uint8Array|undefined} chunk
 * @param {BufferEncoding|undefined} encoding
 * @returns {Buffer|null}
 */
function toBuffer(chunk, encoding) {
  if (chunk === undefined || chunk === null) return null;
  if (Buffer.isBuffer(chunk)) return chunk;
  if (typeof chunk === 'string') return Buffer.from(chunk, encoding || 'utf8');
  return Buffer.from(chunk);
}

/**
 * Create a lightweight gzip response compression middleware using Node's built-in zlib.
 * Skips already-encoded responses, SSE, WebSocket upgrades, HEAD requests, and payloads below threshold.
 *
 * @param {{ enabled?: boolean, thresholdBytes?: number, level?: number }} [options]
 * @returns {import('express').RequestHandler}
 */
function createResponseCompression(options = {}) {
  const envEnabled = process.env.GATEWAY_COMPRESSION_ENABLED !== 'false';
  const enabled = options.enabled ?? envEnabled;
  const thresholdBytes = options.thresholdBytes
    ?? parseInt(process.env.GATEWAY_COMPRESSION_THRESHOLD_BYTES || String(DEFAULT_THRESHOLD_BYTES), 10);
  const rawLevel = options.level
    ?? parseInt(process.env.GATEWAY_COMPRESSION_LEVEL || String(DEFAULT_COMPRESSION_LEVEL), 10);
  const level = Math.min(Math.max(Number.isNaN(rawLevel) ? DEFAULT_COMPRESSION_LEVEL : rawLevel, 1), 9);

  return function responseCompressionMiddleware(req, res, next) {
    if (
      !enabled
      || req.method === 'HEAD'
      || req.headers.upgrade
      || req.headers['x-no-compression']
      || !acceptsGzip(req.headers['accept-encoding'])
    ) {
      return next();
    }

    const originalWriteHead = res.writeHead.bind(res);
    const originalWrite = res.write.bind(res);
    const originalEnd = res.end.bind(res);

    let mode = 'pending'; // 'pending' | 'passthrough' | 'compress'
    let gzipStream = null;
    let bufferedChunks = [];
    let bufferedSize = 0;
    let pendingStatusCode = null;
    let pendingStatusMessage = null;

    function flushHeaders(extraHeaders) {
      if (extraHeaders && typeof extraHeaders === 'object') {
        for (const [key, value] of Object.entries(extraHeaders)) {
          if (value !== undefined) res.setHeader(key, value);
        }
      }
    }

    function commitPendingWriteHead() {
      if (pendingStatusCode === null) return;
      const code = pendingStatusCode;
      const message = pendingStatusMessage;
      pendingStatusCode = null;
      pendingStatusMessage = null;
      if (message) {
        originalWriteHead(code, message);
      } else {
        originalWriteHead(code);
      }
    }

    function commitPassthrough(flushBuffered = true) {
      mode = 'passthrough';
      res.writeHead = originalWriteHead;
      res.write = originalWrite;
      res.end = originalEnd;
      commitPendingWriteHead();
      if (flushBuffered) {
        for (const chunk of bufferedChunks) {
          originalWrite(chunk);
        }
        bufferedChunks = [];
        bufferedSize = 0;
      }
    }

    function commitCompress() {
      mode = 'compress';
      res.removeHeader('Content-Length');
      res.setHeader('Content-Encoding', 'gzip');
      appendVaryAcceptEncoding(res);
      weakenEtag(res);
      res.writeHead = originalWriteHead;
      commitPendingWriteHead();

      gzipStream = zlib.createGzip({ level });
      let waitingForSocketDrain = false;
      gzipStream.on('data', (compressedChunk) => {
        if (!res.writableEnded && originalWrite(compressedChunk) === false) {
          waitingForSocketDrain = true;
          gzipStream.pause();
        }
      });
      res.on('drain', () => {
        if (waitingForSocketDrain) {
          waitingForSocketDrain = false;
          if (gzipStream && !gzipStream.destroyed) {
            gzipStream.resume();
          }
        }
      });
      // Forward gzip writable drain so piped streams (e.g. http-proxy-middleware >16KB) never stall.
      gzipStream.on('drain', () => {
        if (!res.writableEnded && !waitingForSocketDrain) {
          res.emit('drain');
        }
      });
      gzipStream.on('end', () => {
        if (!res.writableEnded) {
          originalEnd();
        }
      });
      gzipStream.on('error', () => {
        if (!res.writableEnded) {
          originalEnd();
        }
      });

      res.on('close', () => {
        if (gzipStream && !gzipStream.destroyed) {
          gzipStream.destroy();
        }
      });

      for (const chunk of bufferedChunks) {
        gzipStream.write(chunk);
      }
      bufferedChunks = [];
      bufferedSize = 0;
    }

    function decideByHeadersIfPossible() {
      if (!canCompressResponse(res)) {
        commitPassthrough();
        return;
      }
      const contentLengthHeader = res.getHeader('Content-Length');
      if (contentLengthHeader !== undefined) {
        const declaredLength = Number.parseInt(String(contentLengthHeader), 10);
        if (!Number.isNaN(declaredLength)) {
          if (declaredLength < thresholdBytes) {
            commitPassthrough();
          } else {
            commitCompress();
          }
        }
      }
    }

    res.writeHead = function interceptedWriteHead(statusCode, statusMessage, headers) {
      if (mode !== 'pending') {
        return originalWriteHead(statusCode, statusMessage, headers);
      }
      res.statusCode = statusCode;
      if (typeof statusMessage === 'string') {
        pendingStatusMessage = statusMessage;
        flushHeaders(headers);
      } else {
        flushHeaders(statusMessage);
      }
      pendingStatusCode = statusCode;
      decideByHeadersIfPossible();
      return res;
    };

    res.write = function interceptedWrite(chunk, encoding, callback) {
      const cb = typeof encoding === 'function' ? encoding : callback;
      const enc = typeof encoding === 'string' ? encoding : undefined;

      if (mode === 'pending') {
        decideByHeadersIfPossible();
      }
      if (mode === 'passthrough') {
        return originalWrite(chunk, encoding, callback);
      }
      if (mode === 'compress') {
        return gzipStream.write(chunk, enc, cb);
      }

      const buf = toBuffer(chunk, enc);
      if (buf && buf.length > 0) {
        bufferedChunks.push(buf);
        bufferedSize += buf.length;
      }
      if (bufferedSize >= thresholdBytes) {
        commitCompress();
      }
      if (typeof cb === 'function') cb();
      return true;
    };

    res.end = function interceptedEnd(chunk, encoding, callback) {
      let cb = callback;
      let enc = encoding;
      let data = chunk;
      if (typeof chunk === 'function') {
        cb = chunk;
        data = undefined;
        enc = undefined;
      } else if (typeof encoding === 'function') {
        cb = encoding;
        enc = undefined;
      }

      if (mode === 'passthrough') {
        return originalEnd(data, enc, cb);
      }

      if (mode === 'compress') {
        if (typeof cb === 'function') res.once('finish', cb);
        if (data !== undefined && data !== null) {
          gzipStream.end(data, enc);
        } else {
          gzipStream.end();
        }
        return res;
      }

      // Still pending at end(): inspect full payload size against threshold
      const buf = toBuffer(data, enc);
      if (buf && buf.length > 0) {
        bufferedChunks.push(buf);
        bufferedSize += buf.length;
      }

      if (bufferedSize >= thresholdBytes && canCompressResponse(res)) {
        commitCompress();
        if (typeof cb === 'function') res.once('finish', cb);
        gzipStream.end();
        return res;
      }

      const finalPayload = bufferedChunks.length > 0 ? Buffer.concat(bufferedChunks) : undefined;
      bufferedChunks = [];
      bufferedSize = 0;
      commitPassthrough(false);
      return originalEnd(finalPayload, undefined, cb);
    };

    return next();
  };
}

module.exports = {
  createResponseCompression,
  acceptsGzip,
  isCompressibleContentType,
};
