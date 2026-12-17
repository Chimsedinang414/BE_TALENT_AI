'use strict';

const DEFAULT_TIMEOUT_MS = 3000;
const MAX_RESULT_WINDOW = 10000;

const SYSTEM_LOG_MAPPING = {
  dynamic: 'strict',
  properties: {
    id: { type: 'keyword' },
    timestamp: { type: 'date' },
    level: { type: 'keyword' },
    service: { type: 'keyword' },
    category: { type: 'keyword' },
    method: { type: 'keyword' },
    path: { type: 'keyword' },
    statusCode: { type: 'integer' },
    durationMs: { type: 'integer' },
    actorId: { type: 'keyword' },
    actorRole: { type: 'keyword' },
    ipAddress: { type: 'keyword' },
    correlationId: { type: 'keyword' },
    message: { type: 'text' },
  },
};

const ANOMALY_ALERT_MAPPING = {
  dynamic: 'strict',
  properties: {
    id: { type: 'keyword' },
    detectedAt: { type: 'date' },
    severity: { type: 'keyword' },
    type: { type: 'keyword' },
    service: { type: 'keyword' },
    sourceIp: { type: 'keyword' },
    actorId: { type: 'keyword' },
    path: { type: 'keyword' },
    occurrenceCount: { type: 'integer' },
    windowSeconds: { type: 'integer' },
    summary: { type: 'text' },
    correlationId: { type: 'keyword' },
  },
};

function createStoreError(message, cause) {
  const err = new Error(message);
  err.code = 'MONITORING_STORAGE_UNAVAILABLE';
  err.statusCode = 503;
  err.cause = cause;
  return err;
}

/**
 * Lightweight Elasticsearch HTTP client for gateway system logs and anomaly alerts.
 * Uses Node's built-in fetch so no extra runtime dependencies are introduced.
 */
class MonitoringElasticsearchStore {
  constructor(options = {}) {
    this.baseUrl = (options.url || process.env.GATEWAY_ELASTICSEARCH_URL || 'http://elasticsearch:9200')
      .replace(/\/+$/, '');
    this.apiKey = options.apiKey ?? process.env.GATEWAY_ELASTICSEARCH_API_KEY ?? '';
    this.logsIndex = options.logsIndex || process.env.GATEWAY_SYSTEM_LOGS_INDEX || 'searchjob_system_logs_v1';
    this.alertsIndex = options.alertsIndex || process.env.GATEWAY_ANOMALIES_INDEX || 'searchjob_security_alerts_v1';
    this.timeoutMs = options.timeoutMs || DEFAULT_TIMEOUT_MS;
    this.fetchImpl = options.fetchImpl || fetch;
    this.initialized = false;
    this.initPromise = null;
  }

  async request(method, path, body, options = {}) {
    const headers = { 'Content-Type': options.contentType || 'application/json' };
    if (this.apiKey) {
      headers.Authorization = `ApiKey ${this.apiKey}`;
    }
    const serializedBody = body === undefined || body === null
      ? undefined
      : (options.rawBody ? body : JSON.stringify(body));
    try {
      const response = await this.fetchImpl(`${this.baseUrl}${path}`, {
        method,
        headers,
        body: serializedBody,
        signal: AbortSignal.timeout(this.timeoutMs),
      });
      const text = await response.text();
      const json = text ? JSON.parse(text) : {};
      return { status: response.status, body: json };
    } catch (err) {
      throw createStoreError('Elasticsearch monitoring store unavailable', err);
    }
  }

  async ensureIndices() {
    if (this.initialized) return;
    if (!this.initPromise) {
      this.initPromise = this._createIndices()
        .then(() => { this.initialized = true; })
        .finally(() => { this.initPromise = null; });
    }
    await this.initPromise;
  }

  async _createIndices() {
    const definitions = [
      [this.logsIndex, SYSTEM_LOG_MAPPING],
      [this.alertsIndex, ANOMALY_ALERT_MAPPING],
    ];
    for (const [indexName, mappings] of definitions) {
      const res = await this.request('PUT', `/${indexName}`, {
        settings: { number_of_shards: 1, number_of_replicas: 0 },
        mappings,
      });
      const alreadyExists = res.status === 400
        && res.body?.error?.type === 'resource_already_exists_exception';
      if (res.status < 200 || (res.status >= 300 && !alreadyExists)) {
        throw createStoreError(`Failed to initialize Elasticsearch index ${indexName}`);
      }
    }
  }

  async indexSystemLog(doc) {
    await this.ensureIndices();
    const res = await this.request('PUT', `/${this.logsIndex}/_doc/${encodeURIComponent(doc.id)}`, doc);
    if (res.status < 200 || res.status >= 300) {
      throw createStoreError('Failed to index system log');
    }
  }

  async indexAnomalyAlert(doc) {
    await this.ensureIndices();
    const res = await this.request('PUT', `/${this.alertsIndex}/_doc/${encodeURIComponent(doc.id)}`, doc);
    if (res.status < 200 || res.status >= 300) {
      throw createStoreError('Failed to index anomaly alert');
    }
  }

  /**
   * Persist a batch of system logs and/or anomaly alerts via Elasticsearch _bulk NDJSON API (G5).
   *
   * @param {Array<{ kind: 'log'|'alert', doc: object }>} entries
   */
  async bulkIndex(entries) {
    if (!Array.isArray(entries) || entries.length === 0) {
      return;
    }
    await this.ensureIndices();

    const lines = [];
    for (const entry of entries) {
      const indexName = entry.kind === 'alert' ? this.alertsIndex : this.logsIndex;
      const action = { index: { _index: indexName } };
      if (entry.doc && entry.doc.id) {
        action.index._id = String(entry.doc.id);
      }
      lines.push(JSON.stringify(action));
      lines.push(JSON.stringify(entry.doc));
    }
    const ndjson = `${lines.join('\n')}\n`;

    const res = await this.request('POST', '/_bulk', ndjson, {
      contentType: 'application/x-ndjson',
      rawBody: true,
    });
    if (res.status < 200 || res.status >= 300) {
      throw createStoreError(`Elasticsearch bulk index failed with HTTP ${res.status}`);
    }
    if (res.body && res.body.errors) {
      const failedCount = Array.isArray(res.body.items)
        ? res.body.items.filter((item) => item?.index?.error).length
        : 1;
      throw createStoreError(`Elasticsearch bulk index reported ${failedCount} failed item(s)`);
    }
  }

  async searchSystemLogs(filters) {
    await this.ensureIndices();
    const query = buildSystemLogQuery(filters);
    const body = {
      query,
      sort: [{ timestamp: 'desc' }, { id: 'desc' }],
      from: Math.min(filters.page * filters.size, MAX_RESULT_WINDOW - filters.size),
      size: filters.size,
      track_total_hits: true,
      aggs: {
        by_level: { terms: { field: 'level', size: 10 } },
      },
    };
    const res = await this._successfulSearch(this.logsIndex, body);
    const total = res.hits?.total?.value ?? 0;
    const byLevel = extractBuckets(res.aggregations?.by_level?.buckets, ['ERROR', 'WARN', 'INFO']);
    return {
      content: (res.hits?.hits || []).map((hit) => hit._source),
      totalElements: total,
      totalPages: total === 0 ? 0 : Math.ceil(total / filters.size),
      size: filters.size,
      number: filters.page,
      summary: { total, byLevel },
    };
  }

  async searchAnomalies(filters) {
    await this.ensureIndices();
    const query = buildAnomalyQuery(filters);
    const body = {
      query,
      sort: [{ detectedAt: 'desc' }, { id: 'desc' }],
      from: Math.min(filters.page * filters.size, MAX_RESULT_WINDOW - filters.size),
      size: filters.size,
      track_total_hits: true,
      aggs: {
        by_severity: { terms: { field: 'severity', size: 10 } },
      },
    };
    const res = await this._successfulSearch(this.alertsIndex, body);
    const total = res.hits?.total?.value ?? 0;
    const bySeverity = extractBuckets(res.aggregations?.by_severity?.buckets, ['HIGH', 'MEDIUM', 'LOW']);
    return {
      content: (res.hits?.hits || []).map((hit) => hit._source),
      totalElements: total,
      totalPages: total === 0 ? 0 : Math.ceil(total / filters.size),
      size: filters.size,
      number: filters.page,
      summary: { total, bySeverity },
    };
  }

  async summarizeAnomalies(filters) {
    await this.ensureIndices();
    const query = buildAnomalyQuery(filters);
    const body = {
      query,
      size: 0,
      track_total_hits: true,
      aggs: {
        by_severity: { terms: { field: 'severity', size: 10 } },
        by_type: { terms: { field: 'type', size: 20 } },
      },
    };
    const res = await this._successfulSearch(this.alertsIndex, body);
    const total = res.hits?.total?.value ?? 0;
    const bySeverity = extractBuckets(res.aggregations?.by_severity?.buckets, ['HIGH', 'MEDIUM', 'LOW']);
    const byType = extractDynamicBuckets(res.aggregations?.by_type?.buckets);
    return { total, bySeverity, byType };
  }

  async pruneOlderThan(retentionDays) {
    if (!retentionDays || retentionDays <= 0) return;
    await this.ensureIndices();
    const cutoff = new Date(Date.now() - retentionDays * 86400 * 1000).toISOString();
    await this.request('POST', `/${this.logsIndex}/_delete_by_query?conflicts=proceed`, {
      query: { range: { timestamp: { lt: cutoff } } },
    });
    await this.request('POST', `/${this.alertsIndex}/_delete_by_query?conflicts=proceed`, {
      query: { range: { detectedAt: { lt: cutoff } } },
    });
  }

  async _successfulSearch(indexName, body) {
    const res = await this.request('POST', `/${indexName}/_search?allow_partial_search_results=false`, body);
    if (res.status < 200 || res.status >= 300 || res.body?.timed_out || (res.body?._shards?.failed || 0) > 0) {
      throw createStoreError(`Elasticsearch search failed on ${indexName}`);
    }
    return res.body;
  }
}

function buildRangeFilter(field, from, to) {
  if (!from && !to) return null;
  const range = {};
  if (from) range.gte = from;
  if (to) range.lte = to;
  return { range: { [field]: range } };
}

function buildSystemLogQuery(filters) {
  const filter = [];
  if (filters.level) filter.push({ term: { level: filters.level } });
  if (filters.service) filter.push({ term: { service: filters.service } });
  if (filters.category) filter.push({ term: { category: filters.category } });
  if (filters.statusCode !== undefined) filter.push({ term: { statusCode: filters.statusCode } });
  const dateRange = buildRangeFilter('timestamp', filters.from, filters.to);
  if (dateRange) filter.push(dateRange);

  const bool = { filter };
  if (filters.keyword) {
    const kw = filters.keyword;
    bool.must = [{
      bool: {
        should: [
          { match_phrase_prefix: { message: kw } },
          { wildcard: { path: { value: `*${escapeWildcard(kw)}*`, case_insensitive: true } } },
          { term: { ipAddress: kw } },
          { term: { correlationId: kw } },
        ],
        minimum_should_match: 1,
      },
    }];
  }
  return { bool };
}

function buildAnomalyQuery(filters) {
  const filter = [];
  if (filters.severity) filter.push({ term: { severity: filters.severity } });
  if (filters.type) filter.push({ term: { type: filters.type } });
  if (filters.service) filter.push({ term: { service: filters.service } });
  const dateRange = buildRangeFilter('detectedAt', filters.from, filters.to);
  if (dateRange) filter.push(dateRange);

  const bool = { filter };
  if (filters.keyword) {
    const kw = filters.keyword;
    bool.must = [{
      bool: {
        should: [
          { match_phrase_prefix: { summary: kw } },
          { wildcard: { path: { value: `*${escapeWildcard(kw)}*`, case_insensitive: true } } },
          { term: { sourceIp: kw } },
          { term: { actorId: kw } },
        ],
        minimum_should_match: 1,
      },
    }];
  }
  return { bool };
}

function escapeWildcard(value) {
  return String(value).replace(/[\\*?]/g, '\\$&');
}

function extractBuckets(buckets, expectedKeys) {
  const result = {};
  for (const key of expectedKeys) result[key] = 0;
  for (const bucket of buckets || []) {
    if (Object.prototype.hasOwnProperty.call(result, bucket.key)) {
      result[bucket.key] = bucket.doc_count || 0;
    }
  }
  return result;
}

function extractDynamicBuckets(buckets) {
  const result = {};
  for (const bucket of buckets || []) {
    result[bucket.key] = bucket.doc_count || 0;
  }
  return result;
}

module.exports = {
  MonitoringElasticsearchStore,
  SYSTEM_LOG_MAPPING,
  ANOMALY_ALERT_MAPPING,
};
