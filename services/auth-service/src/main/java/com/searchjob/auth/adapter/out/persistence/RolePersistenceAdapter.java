package com.searchjob.auth.adapter.out.persistence;

import com.searchjob.auth.adapter.out.persistence.mapper.AuthPersistenceMapper;
import com.searchjob.auth.adapter.out.persistence.repository.RoleJpaRepository;
import com.searchjob.auth.application.port.out.RolePersistencePort;
import com.searchjob.auth.domain.model.Role;
import com.searchjob.auth.domain.model.RoleName;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** JPA adapter implementing {@link RolePersistencePort}. */
@Component
public class RolePersistenceAdapter implements RolePersistencePort {

    private final RoleJpaRepository repository;
    private final AuthPersistenceMapper mapper;

    public RolePersistenceAdapter(RoleJpaRepository repository, AuthPersistenceMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @Override
    public Optional<Role> findByName(RoleName name) {
        return repository.findByName(name).map(mapper::toDomain);
    }

    @Override
    public Role save(Role role) {
        return mapper.toDomain(repository.save(mapper.toEntity(role)));
    }
}
