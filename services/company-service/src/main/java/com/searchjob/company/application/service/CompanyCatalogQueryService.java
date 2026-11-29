package com.searchjob.company.application.service;

import com.searchjob.company.application.dto.response.*;
import com.searchjob.company.application.port.in.CompanyCatalogQueryUseCase;
import com.searchjob.company.application.port.out.CompanyCatalogQueries;
import com.searchjob.company.domain.exception.CompanyException;
import java.util.List;

public final class CompanyCatalogQueryService implements CompanyCatalogQueryUseCase {
  private final CompanyCatalogQueries queries;

  public CompanyCatalogQueryService(CompanyCatalogQueries queries) {
    this.queries = queries;
  }

  public List<IndustryResponse> listIndustries() {
    return queries.industries();
  }

  public IndustryResponse getIndustry(Long id) {
    return queries
        .industry(id)
        .orElseThrow(() -> CompanyException.notFound("INDUSTRY_NOT_FOUND", "Industry not found"));
  }

  public List<IndustryResponse> listIndustriesInCompanies() {
    return queries.industries().stream().filter(i -> i.companyCount() > 0).toList();
  }

  public List<LocationResponse> listLocations() {
    return queries.locations();
  }
}
