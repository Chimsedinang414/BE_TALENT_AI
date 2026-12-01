package com.searchjob.jobpostingservice.infrastructure.persistence.adapter;

import com.searchjob.jobpostingservice.domain.model.*;
import com.searchjob.jobpostingservice.infrastructure.persistence.repository.*;
import com.searchjob.jobpostingservice.infrastructure.persistence.mapper.JobPersistenceMapper;
import org.springframework.stereotype.Component;
import org.springframework.data.domain.*;
import java.util.*;

@Component
public class AdministrativeLocationPersistenceAdapter implements com.searchjob.jobpostingservice.application.port.AdministrativeLocationRepository {
    private final AdministrativeLocationRepository repository;
    public AdministrativeLocationPersistenceAdapter(AdministrativeLocationRepository repository) { this.repository = repository; }
    public boolean existsById(Long id) { return repository.existsById(id); }
    public Optional<AdministrativeLocation> findById(Long id) { return repository.findById(id).map(JobPersistenceMapper::toDomain); }
    public List<AdministrativeLocation> findByParentIdIsNullOrderByNameAscIdAsc() { return repository.findByParentIdIsNullOrderByNameAscIdAsc().stream().map(JobPersistenceMapper::toDomain).toList(); }
    public List<AdministrativeLocation> findByParentIdOrderByNameAscIdAsc(Long id) { return repository.findByParentIdOrderByNameAscIdAsc(id).stream().map(JobPersistenceMapper::toDomain).toList(); }
}
