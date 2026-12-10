package com.searchjob.jobpostingservice.infrastructure.configuration;

import com.searchjob.jobpostingservice.application.port.*;
import com.searchjob.jobpostingservice.application.service.JobMaintenanceService;
import com.searchjob.jobpostingservice.application.usecase.JobMaintenanceUseCase;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import java.time.Clock;

@Configuration
public class MaintenanceConfig {
    @Bean
    JobMaintenanceUseCase jobMaintenanceUseCase(JobMaintenancePort maintenance, CompanyPort companies,
                                               CompanyVisibilityPort visibility, Clock clock,
                                               CacheInvalidationPort caches) {
        return new JobMaintenanceService(maintenance, companies, visibility, clock, caches);
    }
}
