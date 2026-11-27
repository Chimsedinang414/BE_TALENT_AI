package com.searchjob.company.adapter.out.persistence;

import com.searchjob.company.application.dto.request.CompanySearchRequest;
import com.searchjob.company.application.model.PageQuery;
import com.searchjob.company.application.model.PageResult;
import com.searchjob.company.application.port.out.CompanyRepository;
import com.searchjob.company.domain.model.Company;
import com.searchjob.company.domain.model.VerificationStatus;
import jakarta.persistence.EntityManager;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
public class CompanyPersistenceAdapter implements CompanyRepository {
    private final com.searchjob.company.adapter.out.persistence.repository.CompanyRepository repository;
    private final EntityManager em;
    public CompanyPersistenceAdapter(com.searchjob.company.adapter.out.persistence.repository.CompanyRepository repository, EntityManager em) {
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
    @Transactional
    public Company saveAndFlush(Company company) {
        return PersistenceMapper.toDomain(repository.saveAndFlush(PersistenceMapper.toEntity(company, em)));
    }

    @Override
    public PageResult<Company> findAll(PageQuery query) {
        return PageMapping.result(repository.findAll(PageMapping.pageable(query)), query, PersistenceMapper::toDomain);
    }

    @Override
    public PageResult<Company> search(CompanySearchRequest request, PageQuery query) {
        return PageMapping.result(repository.findAll(CompanySpecification.filter(request), PageMapping.pageable(query)), query, PersistenceMapper::toDomain);
    }

    @Override
    public PageResult<Company> findByVerificationStatus(VerificationStatus status, PageQuery query) {
        return PageMapping.result(repository.findByVerificationStatus(status, PageMapping.pageable(query)), query, PersistenceMapper::toDomain);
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
    public boolean existsByIndustryId(Long id) {
        return repository.existsByIndustryId(id);
    }
}
