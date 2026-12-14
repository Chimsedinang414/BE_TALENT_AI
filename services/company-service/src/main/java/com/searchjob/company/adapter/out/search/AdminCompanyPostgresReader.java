package com.searchjob.company.adapter.out.search;

import com.searchjob.company.adapter.out.persistence.CompanySpecification;
import com.searchjob.company.adapter.out.persistence.PageMapping;
import com.searchjob.company.adapter.out.persistence.PersistenceMapper;
import com.searchjob.company.adapter.out.persistence.entity.Company;
import com.searchjob.company.adapter.out.persistence.repository.CompanyRepository;
import com.searchjob.company.application.dto.response.AdminCompanyResponse;
import com.searchjob.company.application.dto.response.CompanyResponse;
import com.searchjob.company.application.dto.response.CompanyResponseMapper;
import com.searchjob.company.application.model.PageQuery;
import com.searchjob.company.application.model.PageResult;
import com.searchjob.company.domain.model.CompanyStatus;
import com.searchjob.company.domain.model.VerificationStatus;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Authoritative PostgreSQL reader for admin moderation queries.
 * Ensures strong read-after-write consistency for verification, suspension, and restoration flows
 * regardless of CQRS/Debezium projection lag.
 */
@Component
@Transactional(readOnly = true)
public class AdminCompanyPostgresReader {
  private final CompanyRepository entities;

  public AdminCompanyPostgresReader(CompanyRepository entities) {
    this.entities = entities;
  }

  public Optional<AdminCompanyResponse> findAdminById(UUID id) {
    return entities.findById(id).map(entity -> toAdminResponse(entity, new HashMap<>()));
  }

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
    Map<Long, Long> industryCounts = new HashMap<>();
    return new PageResult<>(
        result.getContent().stream().map(e -> toAdminResponse(e, industryCounts)).toList(),
        result.getTotalElements(),
        page);
  }

  private AdminCompanyResponse toAdminResponse(Company entity, Map<Long, Long> industryCounts) {
    long industryCompanyCount = 0;
    if (entity.getIndustry() != null) {
      Long industryId = entity.getIndustry().getId();
      industryCompanyCount =
          industryCounts.computeIfAbsent(industryId, entities::countByIndustryId);
    }
    CompanyResponse response =
        CompanyResponseMapper.from(PersistenceMapper.toDomain(entity), industryCompanyCount);
    return AdminCompanyResponse.from(response, entity.getUserId());
  }
}
