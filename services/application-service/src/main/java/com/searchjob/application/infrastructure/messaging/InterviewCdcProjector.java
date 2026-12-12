package com.searchjob.application.infrastructure.messaging;

import com.searchjob.application.domain.Interview;
import com.searchjob.application.usecase.model.InterviewModels.History;
import com.searchjob.application.infrastructure.search.*;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
import java.util.*;

/** Transforms committed appointment rows; independent from business notification events. */
@Component
public final class InterviewCdcProjector {
    private final ObjectMapper mapper;
    private final ElasticsearchProjectionClient elastic;
    private final InterviewSearch search;
    public InterviewCdcProjector(ObjectMapper mapper, ElasticsearchProjectionClient elastic, InterviewSearch search) {
        this.mapper = mapper; this.elastic = elastic; this.search = search;
    }

    /** Only the two appointment CDC tables are accepted; durable tombstones block stale replays. */
    public void project(String value) {
        if (value == null) return;
        var event = mapper.readTree(value);
        if (event.has("payload")) event = event.path("payload");
        var source = event.path("source");
        String table = source.path("table").asText();
        if (!source.path("schema").asText().equals("application") || !Set.of("interviews", "interview_history").contains(table))
            throw new IllegalArgumentException("Unexpected interview CDC source");
        String op = event.path("op").asText();
        if (!Set.of("r", "c", "u", "d").contains(op)) throw new IllegalArgumentException("Invalid CDC operation");
        var row = event.path(op.equals("d") ? "before" : "after");
        UUID id = UUID.fromString(row.path("id").asText());
        long lsn = source.path("lsn").asLong();
        if (lsn <= 0) throw new IllegalArgumentException("Missing CDC LSN");
        var document = new LinkedHashMap<String, Object>();
        document.put("id", id); document.put("deleted", op.equals("d"));
        if (!op.equals("d")) {
            var json = row.path("document");
            if (json.isString()) json = mapper.readTree(json.asText());
            if (!json.isObject()) throw new IllegalArgumentException("Missing complete interview CDC document");
            document.put("document", json);
            if (table.equals("interviews")) {
                var i = mapper.treeToValue(json, Interview.class);
                document.put("applicationId", i.applicationId()); document.put("companyId", i.companyId()); document.put("applicantId", i.applicantId());
                document.put("jobId", i.jobId()); document.put("status", i.status()); document.put("invitationStatus", i.invitationStatus());
                document.put("startTime", i.details().startTime()); document.put("endTime", i.details().endTime()); document.put("version", i.version());
            } else {
                var h = mapper.treeToValue(json, History.class);
                document.put("interviewId", h.interviewId()); document.put("version", h.after().version());
            }
        }
        search.initialize(); elastic.index(table.equals("interviews") ? search.interviewIndex() : search.historyIndex(), id, lsn, document);
    }
}
