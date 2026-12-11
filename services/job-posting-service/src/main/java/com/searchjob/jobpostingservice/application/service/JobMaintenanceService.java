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
    private final CacheInvalidationPort caches;

    public JobMaintenanceService(JobMaintenancePort maintenance, CompanyPort companies, CompanyVisibilityPort visibility, Clock clock) {
        this(maintenance, companies, visibility, clock, names -> {});
    }

    public JobMaintenanceService(JobMaintenancePort maintenance, CompanyPort companies,
                                 CompanyVisibilityPort visibility, Clock clock, CacheInvalidationPort caches) {
        this.maintenance = maintenance;
        this.companies = companies;
        this.visibility = visibility;
        this.clock = clock;
        this.caches = caches;
    }

    public void expire() { maintenance.expireDue(clock.instant()); }

    public void refreshCompanies() {
        boolean updated = false;
        for (var id : maintenance.companiesToRefresh(clock.instant())) {
            var observedAt = clock.instant();
            try {
                var company = companies.getPublic(id);
                boolean eligible = "VERIFIED".equals(company.verificationStatus());
                String companyStatus = "SUSPENDED".equals(company.status()) ? "SUSPENDED" : "ACTIVE";
                visibility.record(id, eligible, companyStatus, observedAt);
                updated = true;
            } catch (JobException exception) {
                if (exception.getType() == JobException.FailureType.NOT_FOUND) {
                    visibility.recordStatus(id, "SUSPENDED", observedAt);
                    updated = true;
                    continue;
                }
                // Dependency failures preserve the company's last known verification.
                continue;
            }
        }
        if (updated) {
            caches.invalidateAfterCommit("jobSearch");
        }
    }
}
