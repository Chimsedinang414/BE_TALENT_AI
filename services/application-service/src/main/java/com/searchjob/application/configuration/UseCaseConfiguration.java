package com.searchjob.application.configuration;

import com.searchjob.application.application.port.in.ApplicationUseCases;
import com.searchjob.application.application.port.out.*;
import com.searchjob.application.application.service.ApplicationService;
import org.springframework.context.annotation.*;
import java.time.Clock;

@Configuration
public class UseCaseConfiguration {
    @Bean
    ApplicationUseCases applicationUseCases(ApplicationStore store, JobGateway jobs, ProfileGateway profiles,
            ResumeStoragePort storage, ApplicationAuditPort audit, Clock clock, UnitOfWork transactions) {
        return new ApplicationService(store, jobs, profiles, storage, audit, clock, transactions);
    }
}
