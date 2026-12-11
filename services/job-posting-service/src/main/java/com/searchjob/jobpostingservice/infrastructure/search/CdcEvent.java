package com.searchjob.jobpostingservice.infrastructure.search;

import java.util.*;
import tools.jackson.databind.*;

/** Validated Debezium envelope; FULL replica identity preserves old relationship IDs. */
public record CdcEvent(String table, long lsn, JsonNode before, JsonNode after) {
  public static CdcEvent parse(String value, ObjectMapper mapper) {
    var e = mapper.readTree(value);
    if (e.has("payload")) e = e.path("payload");
    String op = e.path("op").asText();
    if (!Set.of("r", "c", "u", "d").contains(op)
        || !"jobs".equals(e.path("source").path("schema").asText()))
      throw new IllegalArgumentException("Unexpected CDC envelope");
    String table = e.path("source").path("table").asText();
    if (!Set.of(
            "job_posts",
            "job_requirement_skills",
            "job_post_locations",
            "skills",
            "job_categories",
            "company_visibility",
            "user_visibility")
        .contains(table)) throw new IllegalArgumentException("Unexpected CDC table");
    long lsn = e.path("source").path("lsn").asLong();
    if (lsn <= 0) throw new IllegalArgumentException("Missing WAL LSN");
    var row = e.path(op.equals("d") ? "before" : "after");
    if (!row.isObject() || row.isEmpty()) throw new IllegalArgumentException("Missing CDC row");
    String identity =
        switch (table) {
          case "skills" -> "skill_id";
          case "job_categories" -> "category_id";
          case "company_visibility" -> "company_id";
          case "user_visibility" -> "user_id";
          default -> "job_post_id";
        };
    if (!row.hasNonNull(identity) || row.path(identity).asText().isBlank())
      throw new IllegalArgumentException("Missing CDC identity");
    return new CdcEvent(table, lsn, e.path("before"), e.path("after"));
  }

  public Set<String> values(String column) {
    var ids = new LinkedHashSet<String>();
    for (var row : List.of(before, after))
      if (row.hasNonNull(column)) ids.add(row.path(column).asText());
    return ids;
  }
}
