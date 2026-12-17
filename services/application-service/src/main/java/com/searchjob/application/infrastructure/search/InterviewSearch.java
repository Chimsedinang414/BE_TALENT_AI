package com.searchjob.application.infrastructure.search;

import com.searchjob.application.domain.*;
import com.searchjob.application.usecase.gateway.InterviewQueries;
import com.searchjob.application.usecase.model.InterviewModels.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.*;
import java.util.*;

/** Independent appointment projection; no command-side database access from GET workflows. */
@Component
public final class InterviewSearch implements InterviewQueries {
    private final ElasticsearchProjectionClient elastic;
    private final ObjectMapper mapper;
    private final String index;
    private final String historyIndex;
    private volatile boolean initialized;
    public InterviewSearch(ElasticsearchProjectionClient elastic, ObjectMapper mapper,
            @Value("${application.cqrs.interviews-index:searchjob_interviews_v1}") String index,
            @Value("${application.cqrs.interview-history-index:searchjob_interview_history_v1}") String historyIndex) {
        for (var name : List.of(index, historyIndex)) if (!name.matches("[a-z0-9][a-z0-9_-]*")) throw new IllegalArgumentException("Invalid index name");
        if (index.equals(historyIndex) || List.of(index, historyIndex).stream().anyMatch(n -> n.equals(elastic.applications()) || n.equals(elastic.history())))
            throw new IllegalArgumentException("Interview indices must be distinct");
        this.elastic = elastic; this.mapper = mapper; this.index = index; this.historyIndex = historyIndex;
    }
    public synchronized void initialize() {
        if (initialized) return;
        var fields = new LinkedHashMap<String, Object>();
        for (var key : List.of("id", "applicationId", "companyId", "applicantId", "jobId", "status", "invitationStatus", "interviewId"))
            fields.put(key, Map.of("type", "keyword"));
        fields.put("startTime", Map.of("type", "date_nanos")); fields.put("endTime", Map.of("type", "date_nanos"));
        fields.put("version", Map.of("type", "long")); fields.put("deleted", Map.of("type", "boolean"));
        fields.put("document", Map.of("type", "object", "enabled", false));
        for (var name : List.of(index, historyIndex)) {
            var result = elastic.request("PUT", "/" + name, Map.of("settings", Map.of("number_of_shards", 1, "number_of_replicas", 0),
                    "mappings", Map.of("dynamic", "strict", "properties", fields)));
            if (result.status() / 100 != 2 && !(result.status() == 400 && "resource_already_exists_exception".equals(result.body().path("error").path("type").asText())))
                throw ApplicationException.unavailable("Interview search initialization");
        }
        initialized = true;
    }
    @Scheduled(initialDelay = 0, fixedDelay = 10000)
    public void bootstrap() {
        try { initialize(); } catch (RuntimeException e) { org.slf4j.LoggerFactory.getLogger(getClass()).warn("Interview indices unavailable; retrying initialization"); }
    }
    public Optional<Interview> find(UUID id) {
        var result = elastic.request("GET", "/" + index + "/_doc/" + id, null);
        if (result.status() == 404 && result.body().has("found")) return Optional.empty();
        if (result.status() != 200) throw ApplicationException.unavailable("Interview search");
        var source = result.body().path("_source");
        return source.path("deleted").asBoolean(false) ? Optional.empty() : Optional.of(mapper.treeToValue(source.path("document"), Interview.class));
    }
    public Page list(Caller caller, Filter f) {
        var result = page(index, filters(caller, f), List.of(Map.of("startTime", "asc"), Map.of("id", "asc")),
                (long) (f.page() - 1) * f.pageSize(), f.pageSize());
        return new Page(result.items().stream().map(n -> mapper.treeToValue(n.path("document"), Interview.class)).toList(), result.total(), f.page(), f.pageSize());
    }
    // Explicit upper bound within Elasticsearch max_result_window to prevent unbounded heap loads (4.2 E2).
    private static final int MAX_UNPAGED_RESULTS = 1000;

    public List<Interview> applicationInterviews(Caller caller, UUID id) {
        var result = page(index, filters(caller, new Filter(id, null, null, null, null, null, 1, 100)),
                List.of(Map.of("startTime", "asc"), Map.of("id", "asc")), 0, MAX_UNPAGED_RESULTS);
        return result.items().stream().map(n -> mapper.treeToValue(n.path("document"), Interview.class)).toList();
    }
    private Object filters(Caller caller, Filter f) {
        var filters = new ArrayList<Object>();
        filters.add(term("deleted", false));
        filters.add(term(caller.recruiter() ? "companyId" : "applicantId", caller.recruiter() ? caller.companyId() : caller.userId()));
        if (!caller.recruiter()) filters.add(Map.of("bool", Map.of("must_not", List.of(term("invitationStatus", "draft")))));
        if (f.applicationId() != null) filters.add(term("applicationId", f.applicationId()));
        if (f.jobId() != null) filters.add(term("jobId", f.jobId()));
        if (f.status() != null) filters.add(term("status", f.status()));
        if (f.invitationStatus() != null) filters.add(term("invitationStatus", f.invitationStatus()));
        var range = new LinkedHashMap<String, Object>();
        // Calendar filters include appointments overlapping the requested interval.
        if (f.from() != null) filters.add(Map.of("range", Map.of("endTime", Map.of("gt", f.from().toString()))));
        if (f.to() != null) range.put("lt", f.to().toString());
        if (!range.isEmpty()) filters.add(Map.of("range", Map.of("startTime", range)));
        return Map.of("bool", Map.of("filter", filters));
    }
    public void checkReady() { elastic.successful("GET", "/" + index + "," + historyIndex + "/_stats/docs", null); }
    public List<History> history(UUID id) {
        var result = page(historyIndex, Map.of("bool", Map.of("filter", List.of(term("deleted", false), term("interviewId", id)))),
                List.of(Map.of("version", "asc"), Map.of("id", "asc")), 0, MAX_UNPAGED_RESULTS);
        return result.items().stream().map(n -> mapper.treeToValue(n.path("document"), History.class)).toList();
    }
    private record Slice(List<JsonNode> items, long total) {}
    private Slice page(String name, Object query, Object sort, long offset, int size) {
        // Fast-path (4.2 E1): skip PIT open/close on page 0 when requested size fits in a single batch.
        if (offset == 0 && size <= MAX_UNPAGED_RESULTS
                && !"false".equalsIgnoreCase(System.getenv("ES_SKIP_PIT_ON_FIRST_PAGE"))) {
            var body = new LinkedHashMap<String, Object>();
            body.put("query", query); body.put("sort", sort);
            body.put("size", size); body.put("track_total_hits", true);
            var response = elastic.successful("POST", "/" + name + "/_search?allow_partial_search_results=false", body);
            long total = response.path("hits").path("total").path("value").asLong();
            var items = new ArrayList<JsonNode>();
            for (var hit : response.path("hits").path("hits")) {
                items.add(hit.path("_source"));
            }
            return new Slice(List.copyOf(items), total);
        }
        String pit = elastic.successful("POST", "/" + name + "/_pit?keep_alive=1m", null).path("id").asText();
        if (pit.isBlank()) throw ApplicationException.unavailable("Interview search");
        var items = new ArrayList<JsonNode>();
        long seen = 0, total = 0;
        List<Object> after = null;
        try {
            while (items.size() < size) {
                var body = new LinkedHashMap<String, Object>();
                body.put("pit", Map.of("id", pit, "keep_alive", "1m")); body.put("query", query); body.put("sort", sort);
                body.put("size", (int) Math.min(1000, seen < offset ? offset - seen : size - items.size())); body.put("track_total_hits", true);
                if (after != null) body.put("search_after", after);
                var response = elastic.successful("POST", "/_search", body);
                pit = response.path("pit_id").asText(pit);
                total = response.path("hits").path("total").path("value").asLong();
                var hits = response.path("hits").path("hits");
                if (hits.isEmpty()) break;
                for (var hit : hits) {
                    if (seen++ >= offset) items.add(hit.path("_source"));
                    after = mapper.convertValue(hit.path("sort"), List.class);
                }
                if (seen >= total) break;
            }
            return new Slice(List.copyOf(items), total);
        } finally { elastic.request("DELETE", "/_pit", Map.of("id", pit)); }
    }
    private static Object term(String name, Object value) { return Map.of("term", Map.of(name, value.toString())); }

    public String interviewIndex() { return index; }
    public String historyIndex() { return historyIndex; }
}
