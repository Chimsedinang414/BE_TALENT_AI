package com.searchjob.application.infrastructure.messaging;

import com.searchjob.application.infrastructure.search.ElasticsearchProjectionClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.*;
import java.util.*;

/** Converts database CDC into a versioned, transport-independent read projection. */
@Component
public final class ApplicationCdcProjector {
    private final ObjectMapper mapper;
    private final ElasticsearchProjectionClient elastic;

    public ApplicationCdcProjector(ObjectMapper mapper, ElasticsearchProjectionClient elastic) {
        this.mapper = mapper; this.elastic = elastic;
    }

    public void project(String value) {
        if (value == null) return; // Kafka delete tombstone; the preceding 'd' record handles deletion.
        var event = mapper.readTree(value);
        if (event.has("payload")) event = event.path("payload");
        String operation = required(event, "op");
        if (!Set.of("r", "c", "u", "d").contains(operation))
            throw new IllegalArgumentException("Unsupported CDC operation: " + operation);
        var source = event.path("source");
        if (!"application".equals(required(source, "schema"))) throw new IllegalArgumentException("Unexpected CDC schema");
        String table = required(source, "table");
        String index = switch (table) {
            case "applications" -> elastic.applications();
            case "status_history" -> elastic.history();
            default -> throw new IllegalArgumentException("Unexpected CDC table");
        };
        long lsn = source.path("lsn").asLong(0);
        if (lsn <= 0) throw new IllegalArgumentException("Missing CDC WAL LSN");
        var row = event.path(operation.equals("d") ? "before" : "after");
        UUID id = UUID.fromString(required(row, "id"));
        var document = new LinkedHashMap<String, Object>();
        document.put("id", id.toString()); document.put("cdcLsn", lsn); document.put("deleted", operation.equals("d"));
        if (!operation.equals("d")) {
            if (table.equals("applications")) application(row, document);
            else history(row, document);
        }
        elastic.initialize();
        elastic.index(index, id, lsn, document);
    }

    private void application(JsonNode row, Map<String, Object> out) {
        for (String name : List.of("job_id", "company_id", "applicant_id", "resume_id", "resume_object_key",
                "resume_file_name", "resume_content_type", "status", "created_at", "updated_at"))
            out.put(camel(name), required(row, name));
        for (String name : List.of("resume_size_bytes", "resume_version", "version")) out.put(camel(name), number(row, name));
        out.put("coverLetter", nullable(row, "cover_letter"));
        var job = jsonObject(row, "job_snapshot");
        var applicant = jsonObject(row, "applicant_snapshot");
        out.put("jobSnapshot", job); out.put("applicantSnapshot", applicant);
        out.put("jobTitle", job.get("title")); out.put("applicantName", applicant.get("fullName"));
    }

    private void history(JsonNode row, Map<String, Object> out) {
        for (String name : List.of("application_id", "new_status", "changed_by", "created_at")) out.put(camel(name), required(row, name));
        out.put("previousStatus", nullable(row, "previous_status")); out.put("note", nullable(row, "note"));
        out.put("applicationVersion", number(row, "application_version"));
    }
    private Map<String, Object> jsonObject(JsonNode row, String field) {
        var node = row.path(field);
        if (node.isString()) node = mapper.readTree(node.asText());
        // Never overwrite a complete snapshot with Debezium's unavailable TOAST placeholder.
        if (!node.isObject()) throw new IllegalArgumentException("Missing complete CDC snapshot: " + field + "; configure REPLICA IDENTITY FULL");
        return mapper.convertValue(node, Map.class);
    }
    private static String required(JsonNode node, String field) {
        if (!node.hasNonNull(field) || node.path(field).asText().isBlank()) throw new IllegalArgumentException("Missing CDC field: " + field);
        return node.path(field).asText();
    }
    private static long number(JsonNode node, String field) {
        if (!node.path(field).isIntegralNumber()) throw new IllegalArgumentException("Missing numeric CDC field: " + field);
        return node.path(field).asLong();
    }
    private static String nullable(JsonNode node, String field) { return node.hasNonNull(field) ? node.path(field).asText() : null; }
    private static String camel(String name) {
        var result = new StringBuilder(); boolean upper = false;
        for (char c : name.toCharArray()) { if (c == '_') upper = true; else { result.append(upper ? Character.toUpperCase(c) : c); upper = false; } }
        return result.toString();
    }
}
