package com.searchjob.company.application.port.out;

import com.searchjob.company.domain.model.Company;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CompanyCommandStore {
  Optional<Company> findByUserId(UUID userId);

  Optional<Company> findById(UUID id);

  default Optional<Company> findByIdForUpdate(UUID id) {
    return findById(id);
  }

  default List<UUID> findOwnedCompanyIdsByUserId(UUID userId) {
    return findOwnedCompaniesByUserId(userId).stream().map(Company::getId).toList();
  }

  default List<Company> findOwnedCompaniesByUserId(UUID userId) {
    return findByUserId(userId).map(List::of).orElse(List.of());
  }

  Company saveAndFlush(Company company);

  boolean existsByTaxCodeAndIdNot(String taxCode, UUID id);

  boolean existsByTaxCode(String taxCode);

  long countByIndustryId(Long id);

  boolean existsByIndustryId(Long id);
}
