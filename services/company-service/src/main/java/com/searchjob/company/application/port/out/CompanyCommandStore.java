package com.searchjob.company.application.port.out;

import com.searchjob.company.domain.model.Company;
import java.util.Optional;
import java.util.UUID;

public interface CompanyCommandStore {
  Optional<Company> findByUserId(UUID userId);

  Optional<Company> findById(UUID id);

  Company saveAndFlush(Company company);

  boolean existsByTaxCodeAndIdNot(String taxCode, UUID id);

  boolean existsByTaxCode(String taxCode);

  long countByIndustryId(Long id);

  boolean existsByIndustryId(Long id);
}
