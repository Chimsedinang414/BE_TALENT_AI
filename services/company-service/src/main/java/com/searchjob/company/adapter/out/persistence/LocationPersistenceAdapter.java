package com.searchjob.company.adapter.out.persistence;

import com.searchjob.company.application.port.out.LocationManagementRepository;
import com.searchjob.company.domain.exception.CompanyException;
import com.searchjob.company.domain.exception.FailureType;
import com.searchjob.company.domain.model.Location;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
public class LocationPersistenceAdapter implements LocationManagementRepository {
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

    @Override
    public Optional<Location> findByIdForUpdate(Long id) {
        return repository.findByIdForUpdate(id).map(PersistenceMapper::toDomain);
    }

    @Override
    public boolean existsByNormalizedName(String name, Long excludedId) {
        return repository.existsByNormalizedName(name, excludedId);
    }

    @Override
    public long countCompanies(Long id) {
        return em.createQuery("SELECT count(c) FROM Company c WHERE c.location.id = :id", Long.class)
                .setParameter("id", id).getSingleResult();
    }

    @Override
    @Transactional
    public Location saveAndFlush(Location location) {
        try {
            return PersistenceMapper.toDomain(repository.saveAndFlush(PersistenceMapper.toEntity(location, em)));
        } catch (DataIntegrityViolationException exception) {
            if (exception.getMostSpecificCause().getMessage().contains("uk_locations_normalized_name")) {
                throw new CompanyException(FailureType.CONFLICT, "LOCATION_ALREADY_EXISTS",
                        "A location with this name already exists");
            }
            throw exception;
        }
    }

    @Override
    @Transactional
    public void deleteAndFlush(Location location) {
        try {
            repository.deleteById(location.getId());
            repository.flush();
        } catch (DataIntegrityViolationException exception) {
            throw new CompanyException(FailureType.CONFLICT, "LOCATION_IN_USE",
                    "Cannot delete location while referenced data exists");
        }
    }
}
