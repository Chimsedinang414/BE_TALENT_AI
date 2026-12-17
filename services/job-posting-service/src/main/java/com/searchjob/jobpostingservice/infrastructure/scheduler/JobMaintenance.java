package com.searchjob.jobpostingservice.infrastructure.scheduler;

import com.searchjob.jobpostingservice.application.usecase.JobMaintenanceUseCase;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(name = "jobs.scheduling-enabled", havingValue = "true", matchIfMissing = true)
public class JobMaintenance {
    private final JobMaintenanceUseCase maintenance;
    public JobMaintenance(JobMaintenanceUseCase maintenance) { this.maintenance = maintenance; }
    @Scheduled(fixedDelayString = "${jobs.expiration-delay-ms:600000}", initialDelayString = "${jobs.expiration-delay-ms:600000}")
    @Transactional
    public void expire() { maintenance.expire(); }
    @Scheduled(fixedDelayString = "${jobs.company-refresh-delay-ms:900000}", initialDelayString = "${jobs.company-refresh-delay-ms:900000}")
    public void refreshCompanies() { maintenance.refreshCompanies(); }
}
