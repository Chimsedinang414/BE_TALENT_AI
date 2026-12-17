package com.searchjob.jobpostingservice.infrastructure.search;

import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import tools.jackson.databind.*;

/** Infrastructure-only driver. GET callers never create indices or write projections. */
public final class ProjectionClient {
  private final ObjectMapper mapper;
  private final HttpClient http;
  private final String url, apiKey, index;
  private final Duration timeout;
  private volatile boolean initialized;

  public ProjectionClient(
      ObjectMapper mapper, String url, String apiKey, Duration timeout, String index) {
    if (!index.matches("[a-z0-9][a-z0-9_-]*"))
      throw new IllegalArgumentException("Invalid projection index");
    this.mapper = mapper;
    this.url = url.replaceAll("/+$", "");
    this.apiKey = apiKey;
    this.timeout = timeout;
    this.index = index;
    this.http = HttpClient.newBuilder().connectTimeout(timeout).build();
  }

  public String index() {
    return index;
  }

  public record Result(int status, JsonNode body) {}

  private static RuntimeException unavailable() {
    return new com.searchjob.jobpostingservice.application.exception.JobException(
        com.searchjob.jobpostingservice.application.exception.JobException.FailureType.UNAVAILABLE,
        "JOB_SEARCH_UNAVAILABLE",
        "Job search is unavailable");
  }

  public Result request(String method, String path, Object body) {
    try {
      var b =
          HttpRequest.newBuilder(URI.create(url + path))
              .timeout(timeout)
              .header("Content-Type", "application/json");
      if (!apiKey.isBlank()) b.header("Authorization", "ApiKey " + apiKey);
      var data =
          body == null
              ? HttpRequest.BodyPublishers.noBody()
              : HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body));
      var response =
          http.send(b.method(method, data).build(), HttpResponse.BodyHandlers.ofString());
      return new Result(
          response.statusCode(),
          response.body().isBlank() ? mapper.createObjectNode() : mapper.readTree(response.body()));
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw unavailable();
    } catch (Exception e) {
      throw unavailable();
    }
  }

  public JsonNode successful(String method, String path, Object body) {
    var r = request(method, path, body);
    if (r.status() < 200
        || r.status() >= 300
        || r.body().path("timed_out").asBoolean(false)
        || r.body().path("_shards").path("failed").asInt(0) > 0) throw unavailable();
    return r.body();
  }

  public Optional<JsonNode> find(UUID id) {
    var r = request("GET", "/" + index + "/_doc/" + id, null);
    if (r.status() == 404 && r.body().has("found")) return Optional.empty();
    if (r.status() != 200) throw unavailable();
    return r.body().path("_source").path("deleted").asBoolean(false)
        ? Optional.empty()
        : Optional.of(r.body().path("_source"));
  }

  public synchronized void initialize() {
    if (initialized) return;
    var props = new LinkedHashMap<String, Object>();
    for (String key : List.of("id", "ownerId", "companyId", "status", "currency"))
      props.put(key, Map.of("type", "keyword"));
    for (String key : List.of("name", "title", "description", "location"))
      props.put(key, Map.of("type", "wildcard"));
    for (String key :
        List.of(
            "industryId",
            "locationId",
            "companySize",
            "categoryId",
            "salaryMin",
            "salaryMax",
            "version",
            "cdcLsn")) props.put(key, Map.of("type", "long"));
    for (String key : List.of("createdAt", "updatedAt", "publishedAt", "deadline", "hotUntil"))
      props.put(key, Map.of("type", "date_nanos"));
    for (String key : List.of("deleted", "eligible", "negotiable", "isHot"))
      props.put(key, Map.of("type", "boolean"));
    for (String key : List.of("experienceLevel", "jobType", "workMode", "sortName"))
      props.put(key, Map.of("type", "keyword"));
    props.put(
        "addresses",
        Map.of(
            "type",
            "nested",
            "properties",
            Map.of("provinceId", Map.of("type", "long"), "wardId", Map.of("type", "long"))));
    props.put("model", Map.of("type", "object", "enabled", false));
    var r =
        request(
            "PUT",
            "/" + index,
            Map.of(
                "settings",
                Map.of("number_of_shards", 1, "number_of_replicas", 0),
                "mappings",
                Map.of("dynamic", "strict", "properties", props)));
    if ((r.status() < 200 || r.status() >= 300)
        && !(r.status() == 400
            && "resource_already_exists_exception"
                .equals(r.body().path("error").path("type").asText()))) throw unavailable();
    var mapping = request("PUT", "/" + index + "/_mapping", Map.of("properties", props));
    if (mapping.status() < 200 || mapping.status() >= 300) throw unavailable();
    initialized = true;
  }

  public void index(UUID id, long lsn, Map<String, Object> document) {
    if (lsn <= 0) throw new IllegalArgumentException("Positive WAL LSN required");
    initialize();
    var r =
        request(
            "PUT", "/" + index + "/_doc/" + id + "?version_type=external&version=" + lsn, document);
    if (r.status() == 409
        && "version_conflict_engine_exception".equals(r.body().path("error").path("type").asText()))
      return;
    if (r.status() < 200 || r.status() >= 300) throw unavailable();
  }

  public void checkReady() {
    successful("GET", "/" + index + "/_stats/docs", null);
  }

  public record Page(List<JsonNode> sources, long total) {}

  public Page page(Object query, List<Object> sort, int page, int size) {
    if (page < 0 || page > 10000 || size < 1 || size > 100)
      throw new IllegalArgumentException("Invalid pagination");
    // Fast-path (4.2 E1): skip PIT open/close HTTP round-trips on page 0 (API does not expose pit_id).
    if (page == 0 && !"false".equalsIgnoreCase(System.getenv("ES_SKIP_PIT_ON_FIRST_PAGE"))) {
      var body = new LinkedHashMap<String, Object>();
      body.put("query", query);
      body.put("sort", sort);
      body.put("size", size);
      body.put("track_total_hits", true);
      var r = successful("POST", "/" + index + "/_search?allow_partial_search_results=false", body);
      var hits = r.path("hits").path("hits");
      long total = r.path("hits").path("total").path("value").asLong();
      var values = new ArrayList<JsonNode>();
      hits.forEach(h -> values.add(h.path("_source")));
      return new Page(values, total);
    }
    String pit = successful("POST", "/" + index + "/_pit?keep_alive=1m", null).path("id").asText();
    try {
      long remaining = (long) page * size;
      List<Object> after = null;
      while (true) {
        int take = remaining > 0 ? (int) Math.min(remaining, 1000) : size;
        var body = new LinkedHashMap<String, Object>();
        body.put("query", query);
        body.put("sort", sort);
        body.put("size", take);
        body.put("track_total_hits", true);
        body.put("pit", Map.of("id", pit, "keep_alive", "1m"));
        if (after != null) body.put("search_after", after);
        var r = successful("POST", "/_search?allow_partial_search_results=false", body);
        pit = r.path("pit_id").asText(pit);
        var hits = r.path("hits").path("hits");
        long total = r.path("hits").path("total").path("value").asLong();
        if (remaining == 0) {
          var values = new ArrayList<JsonNode>();
          hits.forEach(h -> values.add(h.path("_source")));
          return new Page(values, total);
        }
        if (hits.isEmpty()) return new Page(List.of(), total);
        remaining -= hits.size();
        after = mapper.convertValue(hits.get(hits.size() - 1).path("sort"), List.class);
      }
    } finally {
      try {
        request("DELETE", "/_pit", Map.of("id", pit));
      } catch (RuntimeException ignored) {
      }
    }
  }

  public static Map<String, Object> term(String field, Object value) {
    return Map.of("term", Map.of(field, value));
  }

  public static Map<String, Object> bool(List<Object> filters) {
    return Map.of("bool", Map.of("filter", filters));
  }

  public static Map<String, Object> contains(String field, String text) {
    String escaped =
        text.strip()
            .toLowerCase(Locale.ROOT)
            .replace("\\", "\\\\")
            .replace("*", "\\*")
            .replace("?", "\\?");
    return Map.of(
        "wildcard", Map.of(field, Map.of("value", "*" + escaped + "*", "case_insensitive", true)));
  }
}
