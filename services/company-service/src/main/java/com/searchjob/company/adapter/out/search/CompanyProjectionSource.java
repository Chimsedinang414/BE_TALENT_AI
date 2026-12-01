package com.searchjob.company.adapter.out.search;

import com.searchjob.company.adapter.out.persistence.PersistenceMapper;
import com.searchjob.company.adapter.out.persistence.repository.CompanyRepository;
import com.searchjob.company.application.dto.response.CompanyResponseMapper;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * CDC worker only. Hydrates joins from one committed database snapshot, outside HTTP query paths.
 */
@Component
public class CompanyProjectionSource {
  private final CompanyRepository entities;
  private final JdbcTemplate jdbc;

  public CompanyProjectionSource(CompanyRepository entities, JdbcTemplate jdbc) {
    this.entities = entities;
    this.jdbc = jdbc;
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Optional<Map<String, Object>> load(UUID id) {
    return entities
        .findById(id)
        .map(
            e -> {
              var data =
                  CompanyResponseMapper.from(
                      PersistenceMapper.toDomain(e),
                      e.getIndustry() == null
                          ? 0
                          : entities.countByIndustryId(e.getIndustry().getId()));
              var d = new LinkedHashMap<String, Object>();
              d.put("id", id);
              d.put("ownerId", e.getUserId());
              d.put("name", data.name().toLowerCase(Locale.ROOT));
              d.put("sortName", data.name());
              d.put("status", data.verificationStatus());
              d.put("operationalStatus", data.status().name());
              d.put("industryId", data.industry() == null ? null : data.industry().id());
              d.put("locationId", data.location() == null ? null : data.location().id());
              d.put("companySize", data.companySize());
              d.put("createdAt", data.createdAt());
              d.put("updatedAt", data.updatedAt());
              d.put("version", data.version());
              d.put("deleted", false);
              d.put("model", data);
              return (Map<String, Object>) d;
            });
  }

  public Set<UUID> affected(CdcEvent event) {
    var ids = new LinkedHashSet<UUID>();
    if (event.table().equals("companies"))
      for (String id : event.values("id")) ids.add(UUID.fromString(id));
    if (event.table().equals("locations"))
      for (String id : event.values("id"))
        ids.addAll(
            jdbc.queryForList(
                "SELECT id FROM company.companies WHERE location_id=?",
                UUID.class,
                Long.parseLong(id)));
    for (String id : event.values("industry_id"))
      ids.addAll(
          jdbc.queryForList(
              "SELECT id FROM company.companies WHERE industry_id=?",
              UUID.class,
              Long.parseLong(id)));
    return ids;
  }
}
