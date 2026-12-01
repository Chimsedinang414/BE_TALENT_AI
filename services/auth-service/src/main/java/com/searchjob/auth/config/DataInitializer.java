package com.searchjob.auth.config;

import com.searchjob.auth.application.port.in.SeedRbacUseCase;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.core.annotation.Order;

/** Startup runner delegating default RBAC initialization to {@link SeedRbacUseCase}. */
@Component
@Order(0)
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
