package com.searchjob.company.adapter.out.search;

import static com.searchjob.company.adapter.out.search.ProjectionClient.*;

import com.searchjob.company.application.dto.request.CompanySearchRequest;
import com.searchjob.company.application.dto.response.*;
import com.searchjob.company.application.model.*;
import com.searchjob.company.application.port.out.CompanyQueries;
import com.searchjob.company.domain.model.CompanyStatus;
import com.searchjob.company.domain.model.VerificationStatus;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.*;

@Component
@ConditionalOnProperty(
    name = "company.cqrs.read-store",
    havingValue = "elasticsearch",
    matchIfMissing = true)
public final class ElasticsearchCompanyQueries implements CompanyQueries {
  private final ProjectionClient elastic;
  private final ObjectMapper mapper;

  public ElasticsearchCompanyQueries(ProjectionClient elastic, ObjectMapper mapper) {
    this.elastic = elastic;
    this.mapper = mapper;
  }

  private CompanyResponse data(JsonNode source) {
    return mapper.treeToValue(source.path("model"), CompanyResponse.class);
  }

  private static UUID ownerId(JsonNode source) {
    String raw = source.path("ownerId").asText("");
    if (raw.isBlank()) {
      return null;
    }
    try {
      return UUID.fromString(raw.trim());
    } catch (IllegalArgumentException ignored) {
      return null;
    }
  }

  public Optional<CompanyResponse> findById(UUID id) {
    return elastic.find(id).map(this::data);
  }

  public Optional<CompanyResponse> findByOwner(UUID owner) {
    var result =
        elastic.page(
            bool(
                new ArrayList<>(
                    List.of(term("deleted", false), term("ownerId", owner.toString())))),
            List.of(Map.of("id", "asc")),
            0,
            1);
    return result.sources().stream().findFirst().map(this::data);
  }

  public PageResult<CompanyResponse> list(VerificationStatus status, PageQuery page) {
    return list(status, null, null, page);
  }

  public PageResult<CompanyResponse> list(
      VerificationStatus verificationStatus, CompanyStatus status, String q, PageQuery page) {
    var result = searchAdminSources(verificationStatus, status, null, q, page);
    return new PageResult<>(
        result.sources().stream().map(this::data).toList(), result.total(), page);
  }

  @Override
  public Optional<AdminCompanyResponse> findAdminById(UUID id) {
    return elastic.find(id).map(src -> AdminCompanyResponse.from(data(src), ownerId(src)));
  }

  @Override
  public PageResult<AdminCompanyResponse> listAdmin(
      VerificationStatus verificationStatus,
      CompanyStatus status,
      UUID ownerUserId,
      String q,
      PageQuery page) {
    var result = searchAdminSources(verificationStatus, status, ownerUserId, q, page);
    return new PageResult<>(
        result.sources().stream()
            .map(src -> AdminCompanyResponse.from(data(src), ownerId(src)))
            .toList(),
        result.total(),
        page);
  }

  private ProjectionClient.Page searchAdminSources(
      VerificationStatus verificationStatus,
      CompanyStatus status,
      UUID ownerUserId,
      String q,
      PageQuery page) {
    var filters = new ArrayList<Object>();
    filters.add(term("deleted", false));
    if (verificationStatus != null) filters.add(term("status", verificationStatus.name()));
    if (status != null) filters.add(term("operationalStatus", status.name()));
    if (ownerUserId != null) filters.add(term("ownerId", ownerUserId.toString()));
    if (q != null && !q.isBlank()) filters.add(contains("name", q));
    return elastic.page(
        bool(filters),
        List.of(Map.of("createdAt", "desc"), Map.of("id", "desc")),
        page.page(),
        page.size());
  }

  public PageResult<CompanySearchResponse> search(CompanySearchRequest q, PageQuery page) {
    var filters = new ArrayList<Object>();
    filters.add(term("deleted", false));
    filters.add(term("operationalStatus", CompanyStatus.ACTIVE.name()));
    if (q.getName() != null && !q.getName().isBlank()) filters.add(contains("name", q.getName()));
    if (q.getIndustryId() != null) filters.add(term("industryId", q.getIndustryId()));
    if (q.getLocationId() != null) filters.add(term("locationId", q.getLocationId()));
    if (q.getMinSize() != null || q.getMaxSize() != null) {
      var range = new LinkedHashMap<String, Object>();
      if (q.getMinSize() != null) range.put("gte", q.getMinSize());
      if (q.getMaxSize() != null) range.put("lte", q.getMaxSize());
      filters.add(Map.of("range", Map.of("companySize", range)));
    }
    var result =
        elastic.page(
            bool(filters),
            List.of(Map.of("sortName", "asc"), Map.of("id", "asc")),
            page.page(),
            page.size());
    return new PageResult<>(
        result.sources().stream()
            .map(this::data)
            .map(
                d ->
                    new CompanySearchResponse(
                        d.id(),
                        d.name(),
                        d.logoUrl(),
                        d.description(),
                        d.website(),
                        d.companySize(),
                        d.address(),
                        d.industry() == null ? null : d.industry().id(),
                        d.location() == null ? null : d.location().id()))
            .toList(),
        result.total(),
        page);
  }
}
