package com.searchjob.company.adapter.out.persistence;

import com.searchjob.company.application.dto.response.*;
import com.searchjob.company.application.port.out.CompanyCatalogQueries;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public final class PostgresCompanyCatalogQueries implements CompanyCatalogQueries {
  private final JdbcTemplate jdbc;

  public PostgresCompanyCatalogQueries(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  private List<IndustryResponse> industries(String where, Object... args) {
    return jdbc.query(
        "SELECT i.industry_id,i.industry_name,i.description,(SELECT count(*) FROM company.companies"
            + " c WHERE c.industry_id=i.industry_id) AS company_count FROM company.industries i "
            + where
            + " ORDER BY i.industry_name,i.industry_id",
        (r, n) -> new IndustryResponse(r.getLong(1), r.getString(2), r.getString(3), r.getLong(4)),
        args);
  }

  public List<IndustryResponse> industries() {
    return industries("");
  }

  public Optional<IndustryResponse> industry(Long id) {
    return industries("WHERE i.industry_id=?", id).stream().findFirst();
  }

  public List<LocationResponse> locations() {
    return jdbc.query(
        "SELECT id,city_name,region FROM company.locations ORDER BY city_name,id",
        (r, n) -> new LocationResponse(r.getLong(1), r.getString(2), r.getString(3)));
  }
}
