package com.searchjob.auth.application.port.out;

import com.searchjob.auth.domain.model.Permission;

import java.util.Optional;

/** Outbound persistence port for RBAC permissions. */
public interface PermissionPersistencePort {

    Optional<Permission> findByResourceAndAction(String resource, String action);

    Permission save(Permission permission);
}
