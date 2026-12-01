package com.searchjob.auth.application.port.in;

import java.util.UUID;

/** Inbound port for evaluating RBAC permissions. */
public interface RbacUseCases {

    boolean checkPermission(UUID userId, String resource, String action);
}
