package com.searchjob.company.adapter.out.persistence;

import com.searchjob.company.application.port.out.CompanyDocumentRepository;
import com.searchjob.company.domain.model.CompanyDocument;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
public class CompanyDocumentPersistenceAdapter implements CompanyDocumentRepository {
    private final com.searchjob.company.adapter.out.persistence.repository.CompanyDocumentRepository repository;
    private final EntityManager em;
    public CompanyDocumentPersistenceAdapter(com.searchjob.company.adapter.out.persistence.repository.CompanyDocumentRepository repository, EntityManager em) {
        this.repository = repository;
        this.em = em;
    }

    @Override
    public List<CompanyDocument> findByCompanyIdOrderByUploadedAtDesc(UUID companyId) {
        return repository.findByCompanyIdOrderByUploadedAtDesc(companyId).stream().map(PersistenceMapper::toDomain).toList();
    }

    @Override
    public Optional<CompanyDocument> findByIdAndCompanyId(UUID id, UUID companyId) {
        return repository.findByIdAndCompanyId(id, companyId).map(PersistenceMapper::toDomain);
    }

    @Override
    public Optional<CompanyDocument> findById(UUID id) {
        return repository.findById(id).map(PersistenceMapper::toDomain);
    }

    @Override
    @Transactional
    public CompanyDocument save(CompanyDocument document) {
        return PersistenceMapper.toDomain(repository.save(PersistenceMapper.toEntity(document, em)));
    }

    @Override
    @Transactional
    public void delete(CompanyDocument document) {
        repository.deleteById(document.getId());
    }
}
