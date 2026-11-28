package com.searchjob.auth.config;

import com.searchjob.auth.application.port.in.SeedRbacUseCase;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

/** Startup runner delegating default RBAC initialization to {@link SeedRbacUseCase}. */
@Component
public class DataInitializer implements CommandLineRunner {

    private final SeedRbacUseCase seedRbacUseCase;

    public DataInitializer(SeedRbacUseCase seedRbacUseCase) {
        this.seedRbacUseCase = seedRbacUseCase;
    }

    @Override
    public void run(String... args) {
        seedRbacUseCase.seedDefaultRolesAndPermissions();
    }
}
