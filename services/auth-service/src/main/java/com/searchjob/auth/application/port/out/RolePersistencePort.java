package com.searchjob.auth.application.port.out;

import com.searchjob.auth.domain.model.Role;
import com.searchjob.auth.domain.model.RoleName;

import java.util.Optional;

/** Outbound persistence port for RBAC roles. */
public interface RolePersistencePort {

    Optional<Role> findByName(RoleName name);

    Role save(Role role);
}
