package com.searchjob.jobpostingservice.application.port;

import com.searchjob.jobpostingservice.domain.model.*;
import com.searchjob.jobpostingservice.application.command.*;
import java.util.*;
import java.time.Instant;

public interface CompanyVisibilityPort {
    void record(UUID companyId, boolean eligible, Instant observedAt);
    default void record(UUID companyId, boolean eligible, String companyStatus, Instant observedAt) {
        record(companyId, eligible && !"SUSPENDED".equals(companyStatus), observedAt);
    }
    default void record(CompanyPort.Company company, Instant observedAt) {
        boolean eligible = "VERIFIED".equals(company.verificationStatus());
        String status = "SUSPENDED".equals(company.status()) ? "SUSPENDED" : "ACTIVE";
        record(company.id(), eligible, status, observedAt);
    }
    default void recordStatus(UUID companyId, String companyStatus, Instant observedAt) {
        record(companyId, !"SUSPENDED".equals(companyStatus), observedAt);
    }
}
