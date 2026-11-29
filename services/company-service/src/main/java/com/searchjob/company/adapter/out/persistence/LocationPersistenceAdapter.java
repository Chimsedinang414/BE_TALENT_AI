package com.searchjob.company.adapter.out.persistence;

import com.searchjob.company.application.port.out.LocationRepository;
import com.searchjob.company.domain.model.Location;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
public class LocationPersistenceAdapter implements LocationRepository {
    private final com.searchjob.company.adapter.out.persistence.repository.LocationRepository repository;
    private final EntityManager em;
    public LocationPersistenceAdapter(com.searchjob.company.adapter.out.persistence.repository.LocationRepository repository, EntityManager em) {
        this.repository = repository;
        this.em = em;
    }

    @Override
    public Optional<Location> findById(Long id) {
        return repository.findById(id).map(PersistenceMapper::toDomain);
    }

    @Override
    public List<Location> findAll(List<String> order) {
        return repository.findAll(PageMapping.sort(order)).stream().map(PersistenceMapper::toDomain).toList();
    }
}
