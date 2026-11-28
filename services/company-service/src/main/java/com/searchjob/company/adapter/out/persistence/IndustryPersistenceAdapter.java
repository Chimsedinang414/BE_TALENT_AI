package com.searchjob.company.adapter.out.persistence;

import com.searchjob.company.application.port.out.IndustryRepository;
import com.searchjob.company.domain.model.Industry;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
public class IndustryPersistenceAdapter implements IndustryRepository {
    private final com.searchjob.company.adapter.out.persistence.repository.IndustryRepository repository;
    private final EntityManager em;
    public IndustryPersistenceAdapter(com.searchjob.company.adapter.out.persistence.repository.IndustryRepository repository, EntityManager em) {
        this.repository = repository;
        this.em = em;
    }

    @Override
    public Optional<Industry> findById(Long id) {
        return repository.findById(id).map(PersistenceMapper::toDomain);
    }

    @Override
    public List<Industry> findAll(List<String> order) {
        return repository.findAll(PageMapping.sort(order)).stream().map(PersistenceMapper::toDomain).toList();
    }

    @Override
    @Transactional
    public Industry save(Industry industry) {
        return PersistenceMapper.toDomain(repository.save(PersistenceMapper.toEntity(industry, em)));
    }

    @Override
    @Transactional
    public void delete(Industry industry) {
        repository.deleteById(industry.getId());
    }

    @Override
    public boolean existsByNameIgnoreCase(String name) {
        return repository.existsByNameIgnoreCase(name);
    }

    @Override
    public boolean existsByNameIgnoreCaseAndIdNot(String name, Long id) {
        return repository.existsByNameIgnoreCaseAndIdNot(name, id);
    }
}
