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
    return findByUserId(userId).map(c -> List.of(c.getId())).orElse(List.of());
  }

  Company saveAndFlush(Company company);

  boolean existsByTaxCodeAndIdNot(String taxCode, UUID id);

  boolean existsByTaxCode(String taxCode);

  long countByIndustryId(Long id);

  default java.util.Map<Long, Long> countCompaniesByIndustry() {
    throw new UnsupportedOperationException("Industry usage aggregation is not implemented");
  }

  boolean existsByIndustryId(Long id);
}
