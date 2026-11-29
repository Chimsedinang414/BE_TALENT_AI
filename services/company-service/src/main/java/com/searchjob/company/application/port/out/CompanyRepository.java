package com.searchjob.company.application.port.out;

import com.searchjob.company.application.dto.request.CompanySearchRequest;
import com.searchjob.company.application.model.PageQuery;
import com.searchjob.company.application.model.PageResult;
import com.searchjob.company.domain.model.Company;
import com.searchjob.company.domain.model.VerificationStatus;
import java.util.Optional;
import java.util.UUID;

public interface CompanyRepository {
    Optional<Company> findByUserId(UUID userId);
    Optional<Company> findById(UUID id);
    Company saveAndFlush(Company company);
    PageResult<Company> findAll(PageQuery query);
    PageResult<Company> search(CompanySearchRequest request, PageQuery query);
    PageResult<Company> findByVerificationStatus(VerificationStatus status, PageQuery query);
    boolean existsByTaxCodeAndIdNot(String taxCode, UUID id);
    boolean existsByTaxCode(String taxCode);
    long countByIndustryId(Long id);
    boolean existsByIndustryId(Long id);
}
