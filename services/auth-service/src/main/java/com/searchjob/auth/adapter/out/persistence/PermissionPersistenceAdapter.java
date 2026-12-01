package com.searchjob.auth.adapter.out.persistence;

import com.searchjob.auth.adapter.out.persistence.mapper.AuthPersistenceMapper;
import com.searchjob.auth.adapter.out.persistence.repository.PermissionJpaRepository;
import com.searchjob.auth.application.port.out.PermissionPersistencePort;
import com.searchjob.auth.domain.model.Permission;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** JPA adapter implementing {@link PermissionPersistencePort}. */
@Component
public class PermissionPersistenceAdapter implements PermissionPersistencePort {

    private final PermissionJpaRepository repository;
    private final AuthPersistenceMapper mapper;

    public PermissionPersistenceAdapter(PermissionJpaRepository repository, AuthPersistenceMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @Override
    public Optional<Permission> findByResourceAndAction(String resource, String action) {
        return repository.findByResourceAndAction(resource, action).map(mapper::toDomain);
    }

    @Override
    public Permission save(Permission permission) {
        return mapper.toDomain(repository.save(mapper.toEntity(permission)));
    }
}
