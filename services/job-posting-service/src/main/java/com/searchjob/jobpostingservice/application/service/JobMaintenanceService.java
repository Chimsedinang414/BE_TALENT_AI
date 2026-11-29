package com.searchjob.jobpostingservice.application.service;

import com.searchjob.jobpostingservice.application.exception.JobException;
import com.searchjob.jobpostingservice.application.port.*;
import com.searchjob.jobpostingservice.application.usecase.JobMaintenanceUseCase;
import java.time.Clock;

public class JobMaintenanceService implements JobMaintenanceUseCase {
    private final JobMaintenancePort maintenance;
    private final CompanyPort companies;
    private final CompanyVisibilityPort visibility;
    private final Clock clock;
    public JobMaintenanceService(JobMaintenancePort maintenance, CompanyPort companies, CompanyVisibilityPort visibility, Clock clock) {
        this.maintenance = maintenance;
        this.companies = companies;
        this.visibility = visibility;
        this.clock = clock;
    }
    public void expire() { maintenance.expireDue(clock.instant()); }
    public void refreshCompanies() {
        for (var id : maintenance.companiesToRefresh(clock.instant())) {
            var observedAt = clock.instant();
            boolean eligible;
            try { eligible = "VERIFIED".equals(companies.getPublic(id).verificationStatus()); }
            // Dependency failures preserve the company's last known verification.
            catch (JobException exception) { continue; }
            visibility.record(id, eligible, observedAt);
        }
    }
}
