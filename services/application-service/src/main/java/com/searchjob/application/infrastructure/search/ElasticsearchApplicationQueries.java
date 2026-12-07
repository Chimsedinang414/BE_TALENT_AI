package com.searchjob.application.infrastructure.search;

import com.searchjob.application.domain.ApplicationException;
import com.searchjob.application.domain.ApplicationStatus;
import com.searchjob.application.usecase.gateway.ApplicationQueries;
import com.searchjob.application.usecase.model.*;
import com.searchjob.application.usecase.model.UseCaseResults.*;
import com.searchjob.application.usecase.model.RecruiterStatistics.*;
import java.time.Instant;
import java.time.LocalDate;
import static com.searchjob.application.usecase.model.RecruiterStatistics.ZONE;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.util.*;

@Component
public final class ElasticsearchApplicationQueries implements ApplicationQueries {
    private final ElasticsearchProjectionClient elastic;
    private final ObjectMapper mapper;
    private static final List<Object> APPLICATION_SORT = List.of(Map.of("createdAt", "desc"), Map.of("id", "desc"));

    public ElasticsearchApplicationQueries(ElasticsearchProjectionClient elastic, ObjectMapper mapper) {
        this.elastic = elastic; this.mapper = mapper;
    }

    public Optional<ApplicationReadModel> findById(UUID id) {
        var result = elastic.request("GET", "/" + elastic.applications() + "/_doc/" + id, null);
        if (result.status() == 404 && result.body().has("found")) return Optional.empty();
        if (result.status() != 200) throw ApplicationException.unavailable("Application search");
        var source = result.body().path("_source");
        if (source.path("deleted").asBoolean(false)) return Optional.empty();
        return Optional.of(new ApplicationReadModel(data(source), new ResumeReference(source.path("resumeObjectKey").asText())));
    }

    public boolean existsByJobId(UUID job) { return exists(filters(null, job, null, null)); }
    public boolean existsByJobIdAndCompanyId(UUID job, UUID company) { return exists(filters(null, job, company, null)); }
    private boolean exists(Map<String, Object> query) {
        return elastic.successful("POST", "/" + elastic.applications() + "/_count", Map.of("query", query)).path("count").asLong() > 0;
    }

    public PageData<ApplicationData> list(UUID applicant, UUID job, UUID company, ApplicationStatus status, int page, int size) {
        if (page < 0 || page > 10000 || size < 1 || size > 100) throw new IllegalArgumentException("Invalid pagination");
        var result = page(elastic.applications(), filters(applicant, job, company, status), APPLICATION_SORT, (long) page * size, size);
        var items = result.hits().stream().map(hit -> data(hit.path("_source"))).toList();
        return new PageData<>(items, page, size, result.total(), (int) ((result.total() + size - 1) / size));
    }

    public Summary recruiterSummary(UUID company) {
        var body = new LinkedHashMap<String, Object>();
        body.put("size", 0);
        body.put("track_total_hits", true);
        body.put("query", filters(null, null, Objects.requireNonNull(company), null));
        var aggregations = new LinkedHashMap<String, Object>();
        for (var status : List.of(ApplicationStatus.reviewing, ApplicationStatus.hired, ApplicationStatus.rejected))
            aggregations.put(status.name(), Map.of("filter", term("status", status.name())));
        body.put("aggs", aggregations);
        var response = search("/" + elastic.applications() + "/_search", body);
        var aggs = response.path("aggregations");
        return new Summary(response.path("hits").path("total").path("value").asLong(),
                aggs.path("reviewing").path("doc_count").asLong(), aggs.path("hired").path("doc_count").asLong(),
                aggs.path("rejected").path("doc_count").asLong());
    }

    public Counts recruiterApplicationCounts(UUID company, Instant from, Instant to, boolean daily) {
        var queryFilters = new ArrayList<Object>();
        queryFilters.add(term("deleted", false));
        queryFilters.add(term("companyId", Objects.requireNonNull(company).toString()));
        var range = new LinkedHashMap<String, Object>();
        // date_nanos cannot represent pre-epoch dates. An explicit lower bound also avoids
        // Elasticsearch 8.12 converting an unbounded Long.MIN_VALUE range to milliseconds.
        range.put("gte", (from == null ? Instant.EPOCH : from).toString());
        range.put("lt", to.toString());
        queryFilters.add(Map.of("range", Map.of("createdAt", range)));
        var body = new LinkedHashMap<String, Object>();
        body.put("size", 0);
        body.put("track_total_hits", true);
        body.put("query", Map.of("bool", Map.of("filter", queryFilters)));
        body.put("aggs", Map.of("applications_over_time", Map.of("date_histogram", Map.of(
                "field", "createdAt", "calendar_interval", daily ? "day" : "month", "time_zone", ZONE.getId(),
                "format", "yyyy-MM-dd", "min_doc_count", 1))));
        var response = search("/" + elastic.applications() + "/_search", body);
        var buckets = new ArrayList<Bucket>();
        for (var bucket : response.path("aggregations").path("applications_over_time").path("buckets"))
            buckets.add(new Bucket(LocalDate.parse(bucket.path("key_as_string").asText()), bucket.path("doc_count").asLong()));
        return new Counts(response.path("hits").path("total").path("value").asLong(), List.copyOf(buckets));
    }

    public List<History> history(UUID id) {
        var result = new ArrayList<History>();
        Map<String, Object> query = Map.of("bool", Map.of("filter", List.of(term("applicationId", id.toString()), term("deleted", false))));
        // A PIT and search_after also preserve the existing unbounded history contract beyond 10k entries.
        String pit = openPit(elastic.history());
        try {
            List<Object> after = null;
            while (true) {
                var body = searchBody(query, List.of(Map.of("applicationVersion", "asc"), Map.of("id", "asc")), 1000);
                body.put("pit", Map.of("id", pit, "keep_alive", "1m"));
                if (after != null) body.put("search_after", after);
                var response = search("/_search", body);
                pit = response.path("pit_id").asText(pit);
                var hits = response.path("hits").path("hits");
                for (var hit : hits) {
                    var s = hit.path("_source");
                    result.add(new History(UUID.fromString(s.path("id").asText()), nullable(s, "previousStatus"),
                            s.path("newStatus").asText(), UUID.fromString(s.path("changedBy").asText()), nullable(s, "note"),
                            java.time.Instant.parse(s.path("createdAt").asText()), s.path("applicationVersion").asLong()));
                }
                if (hits.size() < 1000) break;
                after = mapper.convertValue(hits.get(hits.size() - 1).path("sort"), List.class);
            }
            return List.copyOf(result);
        } finally { closePit(pit); }
    }

    private record Hits(List<JsonNode> hits, long total) {}
    private Hits page(String index, Map<String, Object> query, List<Object> sort, long offset, int size) {
        if (offset + size <= 10000) {
            var body = searchBody(query, sort, size); body.put("from", offset);
            return hits(search("/" + index + "/_search", body));
        }
        // Preserve the public page/size contract without increasing Elasticsearch's result window.
        String pit = openPit(index);
        try {
            long skipped = 0;
            List<Object> after = null;
            while (true) {
                int batch = skipped < offset ? (int) Math.min(1000, offset - skipped) : size;
                var body = searchBody(query, sort, batch);
                body.put("pit", Map.of("id", pit, "keep_alive", "1m"));
                if (after != null) body.put("search_after", after);
                var response = search("/_search", body);
                pit = response.path("pit_id").asText(pit);
                var result = hits(response);
                if (offset >= result.total()) return new Hits(List.of(), result.total());
                if (skipped == offset) return result;
                if (result.hits().isEmpty()) return new Hits(List.of(), result.total());
                skipped += result.hits().size();
                after = mapper.convertValue(result.hits().get(result.hits().size() - 1).path("sort"), List.class);
            }
        } finally { closePit(pit); }
    }
    private JsonNode search(String path, Object body) { return elastic.successful("POST", path + "?allow_partial_search_results=false", body); }
    private String openPit(String index) { return elastic.successful("POST", "/" + index + "/_pit?keep_alive=1m", null).path("id").asText(); }
    private void closePit(String pit) { try { elastic.request("DELETE", "/_pit", Map.of("id", pit)); } catch (RuntimeException ignored) { /* expires after 1m */ } }
    private Hits hits(JsonNode response) {
        var items = new ArrayList<JsonNode>(); response.path("hits").path("hits").forEach(items::add);
        return new Hits(items, response.path("hits").path("total").path("value").asLong());
    }
    private static LinkedHashMap<String, Object> searchBody(Object query, Object sort, int size) {
        var body = new LinkedHashMap<String, Object>();
        body.put("query", query); body.put("sort", sort); body.put("size", size); body.put("track_total_hits", true);
        return body;
    }
    private static Map<String, Object> term(String field, Object value) { return Map.of("term", Map.of(field, value)); }
    private static Map<String, Object> filters(UUID applicant, UUID job, UUID company, ApplicationStatus status) {
        var filters = new ArrayList<Object>(); filters.add(term("deleted", false));
        if (applicant != null) filters.add(term("applicantId", applicant.toString()));
        if (job != null) filters.add(term("jobId", job.toString()));
        if (company != null) filters.add(term("companyId", company.toString()));
        if (status != null) filters.add(term("status", status.name()));
        return Map.of("bool", Map.of("filter", filters));
    }
    private ApplicationData data(JsonNode source) {
        var data = source.deepCopy();
        // Only the public use-case fields enter the presenter (never storage keys or CDC metadata).
        if (data instanceof tools.jackson.databind.node.ObjectNode object) {
            for (String key : List.of("resumeObjectKey", "cdcLsn", "deleted", "jobTitle", "applicantName")) object.remove(key);
        }
        return mapper.treeToValue(data, ApplicationData.class);
    }
    private static String nullable(JsonNode node, String field) { return node.path(field).isNull() || node.path(field).isMissingNode() ? null : node.path(field).asText(); }
}
