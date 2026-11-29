package com.searchjob.company.adapter.out.search;

import java.util.*;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public final class CdcProjector {
  private final CompanyProjectionSource source;
  private final ProjectionClient elastic;
  private final ObjectMapper mapper;

  public CdcProjector(
      CompanyProjectionSource source, ProjectionClient elastic, ObjectMapper mapper) {
    this.source = source;
    this.elastic = elastic;
    this.mapper = mapper;
  }

  public void project(String value) {
    if (value == null) return;
    var event = CdcEvent.parse(value, mapper);
    var ids = source.affected(event);
    if (ids.isEmpty() && Set.of("companies", "job_posts").contains(event.table()))
      throw new IllegalArgumentException("Missing aggregate identity");
    for (var id : ids) {
      var doc =
          source.load(id).orElseGet(() -> new LinkedHashMap<>(Map.of("id", id, "deleted", true)));
      doc.put("cdcLsn", event.lsn());
      elastic.index(id, event.lsn(), doc);
    }
  }
}
