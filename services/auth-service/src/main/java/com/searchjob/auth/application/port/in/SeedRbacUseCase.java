package com.searchjob.auth.application.port.in;

/** Inbound port for synchronizing baseline platform roles and permissions on startup. */
public interface SeedRbacUseCase {

    void seedDefaultRolesAndPermissions();
}
