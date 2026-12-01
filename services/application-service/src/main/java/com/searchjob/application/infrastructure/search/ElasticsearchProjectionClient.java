package com.searchjob.application.infrastructure.search;

import com.searchjob.application.domain.ApplicationException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;

/** Small HTTP driver shared by the query adapter and CDC projector; no JPA dependencies. */
public final class ElasticsearchProjectionClient {
    private final ObjectMapper mapper;
    private final HttpClient http;
    private final String url;
    private final String apiKey;
    private final Duration timeout;
    private final String applications;
    private final String history;
    private volatile boolean initialized;

    public ElasticsearchProjectionClient(ObjectMapper mapper, String url, String apiKey, Duration timeout,
            String applications, String history) {
        if (!applications.matches("[a-z0-9][a-z0-9_-]*") || !history.matches("[a-z0-9][a-z0-9_-]*")
                || applications.equals(history)) throw new IllegalArgumentException("Invalid CQRS index names");
        this.mapper = mapper; this.url = url.replaceAll("/+$", ""); this.apiKey = apiKey;
        this.timeout = timeout; this.applications = applications; this.history = history;
        this.http = HttpClient.newBuilder().connectTimeout(timeout).build();
    }

    public String applications() { return applications; }
    public String history() { return history; }

    public record Result(int status, JsonNode body) {}
    public Result request(String method, String path, Object body) {
        try {
            var builder = HttpRequest.newBuilder(URI.create(url + path)).timeout(timeout)
                    .header("Content-Type", "application/json");
            if (!apiKey.isBlank()) builder.header("Authorization", "ApiKey " + apiKey);
            var payload = body == null ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body));
            var response = http.send(builder.method(method, payload).build(), HttpResponse.BodyHandlers.ofString());
            var json = response.body().isBlank() ? mapper.createObjectNode() : mapper.readTree(response.body());
            return new Result(response.statusCode(), json);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt(); throw ApplicationException.unavailable("Application search");
        } catch (Exception e) { throw ApplicationException.unavailable("Application search"); }
    }

    public JsonNode successful(String method, String path, Object body) {
        var result = request(method, path, body);
        if (result.status() < 200 || result.status() >= 300 || result.body().path("timed_out").asBoolean(false)
                || result.body().path("_shards").path("failed").asInt(0) > 0)
            throw ApplicationException.unavailable("Application search");
        return result.body();
    }

    /** Called by startup/projector only. Query endpoints never create or modify indices. */
    public synchronized void initialize() {
        if (initialized) return;
        createIndex(applications, applicationMapping());
        createIndex(history, historyMapping());
        initialized = true;
    }

    private void createIndex(String name, Map<String, Object> mapping) {
        var result = request("PUT", "/" + name, Map.of("settings", Map.of("number_of_shards", 1,
                "number_of_replicas", 0), "mappings", mapping));
        if (result.status() >= 200 && result.status() < 300) return;
        if (result.status() == 400 && "resource_already_exists_exception".equals(result.body().path("error").path("type").asText())) return;
        throw ApplicationException.unavailable("Application search initialization");
    }

    public void checkReady() {
        successful("GET", "/" + applications + "," + history + "/_stats/docs", null);
    }

    /** WAL LSN orders CDC updates independently of the business @Version (including SQL repairs).
     * Durable soft tombstones prevent an old replay from resurrecting physically deleted rows. */
    public void index(String index, UUID id, long lsn, Map<String, Object> document) {
        if (lsn <= 0) throw new IllegalArgumentException("CDC event must include a positive WAL LSN");
        var result = request("PUT", "/" + index + "/_doc/" + id + "?version_type=external&version=" + lsn, document);
        if (result.status() == 409 && "version_conflict_engine_exception".equals(result.body().path("error").path("type").asText())) return;
        if (result.status() < 200 || result.status() >= 300)
            throw ApplicationException.unavailable("Application projection indexing");
    }

    private static Map<String, Object> field(String type) { return Map.of("type", type); }
    private static Map<String, Object> applicationMapping() {
        var properties = new LinkedHashMap<String, Object>();
        for (String key : List.of("id", "jobId", "companyId", "applicantId", "resumeId", "status", "resumeObjectKey",
                "resumeFileName", "resumeContentType")) properties.put(key, field("keyword"));
        for (String key : List.of("version", "resumeVersion", "resumeSizeBytes", "cdcLsn")) properties.put(key, field("long"));
        for (String key : List.of("createdAt", "updatedAt")) properties.put(key, field("date_nanos"));
        properties.put("deleted", field("boolean"));
        properties.put("coverLetter", field("text"));
        // Preserve arbitrary historical snapshot structure without dynamic field explosion.
        properties.put("jobSnapshot", Map.of("type", "object", "enabled", false));
        properties.put("applicantSnapshot", Map.of("type", "object", "enabled", false));
        properties.put("jobTitle", field("text")); properties.put("applicantName", field("text"));
        return Map.of("dynamic", "strict", "properties", properties);
    }

    private static Map<String, Object> historyMapping() {
        return Map.of("dynamic", "strict", "properties", Map.ofEntries(
                Map.entry("id", field("keyword")), Map.entry("applicationId", field("keyword")),
                Map.entry("previousStatus", field("keyword")), Map.entry("newStatus", field("keyword")),
                Map.entry("changedBy", field("keyword")), Map.entry("note", field("text")),
                Map.entry("createdAt", field("date_nanos")), Map.entry("applicationVersion", field("long")),
                Map.entry("cdcLsn", field("long")), Map.entry("deleted", field("boolean"))));
    }
}
