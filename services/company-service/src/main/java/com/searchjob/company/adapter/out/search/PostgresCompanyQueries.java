package com.searchjob.company.adapter.out.search;

import com.searchjob.company.adapter.out.persistence.CompanySpecification;
import com.searchjob.company.adapter.out.persistence.PageMapping;
import com.searchjob.company.adapter.out.persistence.repository.CompanyRepository;
import com.searchjob.company.application.dto.request.CompanySearchRequest;
import com.searchjob.company.application.dto.response.*;
import com.searchjob.company.application.model.*;
import com.searchjob.company.application.port.out.CompanyQueries;
import com.searchjob.company.domain.model.CompanyStatus;
import com.searchjob.company.domain.model.VerificationStatus;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** Explicit rollout mode; never selected automatically when Elasticsearch fails. */
@Component
@Transactional(readOnly = true)
@ConditionalOnProperty(name = "company.cqrs.read-store", havingValue = "postgres")
public class PostgresCompanyQueries implements CompanyQueries {
  private final CompanyRepository entities;
  private final CompanyProjectionSource source;
  private final ObjectMapper mapper;

  public PostgresCompanyQueries(
      CompanyRepository entities, CompanyProjectionSource source, ObjectMapper mapper) {
    this.entities = entities;
    this.source = source;
    this.mapper = mapper;
  }

  public Optional<CompanyResponse> findById(UUID id) {
    return source.load(id).map(d -> mapper.convertValue(d.get("model"), CompanyResponse.class));
  }

  public Optional<CompanyResponse> findByOwner(UUID id) {
    return entities.findByUserId(id).flatMap(e -> findById(e.getId()));
  }

  public PageResult<CompanyResponse> list(VerificationStatus status, PageQuery page) {
    return list(status, null, null, page);
  }

  public PageResult<CompanyResponse> list(
      VerificationStatus verificationStatus, CompanyStatus status, String q, PageQuery page) {
    var result =
        entities.findAll(
            CompanySpecification.adminFilter(verificationStatus, status, q),
            PageMapping.pageable(page));
    return new PageResult<>(
        result.getContent().stream().map(e -> findById(e.getId()).orElseThrow()).toList(),
        result.getTotalElements(),
        page);
  }

  @Override
  public Optional<AdminCompanyResponse> findAdminById(UUID id) {
    return entities
        .findById(id)
        .flatMap(e -> findById(e.getId()).map(r -> AdminCompanyResponse.from(r, e.getUserId())));
  }

  @Override
  public PageResult<AdminCompanyResponse> listAdmin(
      VerificationStatus verificationStatus,
      CompanyStatus status,
      UUID ownerUserId,
      String q,
      PageQuery page) {
    var result =
        entities.findAll(
            CompanySpecification.adminFilter(verificationStatus, status, ownerUserId, q),
            PageMapping.pageable(page));
    return new PageResult<>(
        result.getContent().stream()
            .map(e -> AdminCompanyResponse.from(findById(e.getId()).orElseThrow(), e.getUserId()))
            .toList(),
        result.getTotalElements(),
        page);
  }

  public PageResult<CompanySearchResponse> search(CompanySearchRequest request, PageQuery page) {
    var result = entities.findAll(CompanySpecification.filter(request), PageMapping.pageable(page));
    return new PageResult<>(
        result.getContent().stream()
            .map(
                e ->
                    new CompanySearchResponse(
                        e.getId(),
                        e.getName(),
                        e.getLogoUrl(),
                        e.getDescription(),
                        e.getWebsite(),
                        e.getCompanySize(),
                        e.getAddress(),
                        e.getIndustry() == null ? null : e.getIndustry().getId(),
                        e.getLocation() == null ? null : e.getLocation().getId()))
            .toList(),
        result.getTotalElements(),
        page);
  }
}
