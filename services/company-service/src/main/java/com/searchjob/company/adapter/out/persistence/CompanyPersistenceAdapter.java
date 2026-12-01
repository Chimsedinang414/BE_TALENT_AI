package com.searchjob.company.adapter.out.persistence;

import com.searchjob.company.application.port.out.CompanyCommandStore;
import com.searchjob.company.domain.model.Company;
import jakarta.persistence.EntityManager;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
public class CompanyPersistenceAdapter implements CompanyCommandStore {
  private final com.searchjob.company.adapter.out.persistence.repository.CompanyRepository
      repository;
  private final EntityManager em;

  public CompanyPersistenceAdapter(
      com.searchjob.company.adapter.out.persistence.repository.CompanyRepository repository,
      EntityManager em) {
    this.repository = repository;
    this.em = em;
  }

  @Override
  public Optional<Company> findByUserId(UUID userId) {
    return repository.findByUserId(userId).map(PersistenceMapper::toDomain);
  }

  @Override
  public Optional<Company> findById(UUID id) {
    return repository.findById(id).map(PersistenceMapper::toDomain);
  }

  @Override
  public Optional<Company> findByIdForUpdate(UUID id) {
    return repository.findByIdForUpdate(id).map(PersistenceMapper::toDomain);
  }

  @Override
  public java.util.List<UUID> findOwnedCompanyIdsByUserId(UUID userId) {
    return repository.findIdsByUserId(userId);
  }

  @Override
  @Transactional
  public Company saveAndFlush(Company company) {
    return PersistenceMapper.toDomain(
        repository.saveAndFlush(PersistenceMapper.toEntity(company, em)));
  }

  @Override
  public boolean existsByTaxCodeAndIdNot(String taxCode, UUID id) {
    return repository.existsByTaxCodeAndIdNot(taxCode, id);
  }

  @Override
  public boolean existsByTaxCode(String taxCode) {
    return repository.existsByTaxCode(taxCode);
  }

  @Override
  public long countByIndustryId(Long id) {
    return repository.countByIndustryId(id);
  }

  @Override
  public java.util.Map<Long, Long> countCompaniesByIndustry() {
    return repository.countCompaniesByIndustry().stream().collect(java.util.stream.Collectors.toMap(
        com.searchjob.company.adapter.out.persistence.repository.CompanyRepository.IndustryUsage::getIndustryId,
        com.searchjob.company.adapter.out.persistence.repository.CompanyRepository.IndustryUsage::getCompanyCount));
  }

  @Override
  public boolean existsByIndustryId(Long id) {
    return repository.existsByIndustryId(id);
  }
}
