package com.searchjob.jobpostingservice.application.port;

import com.searchjob.jobpostingservice.domain.model.*;
import com.searchjob.jobpostingservice.application.command.*;
import java.util.*;
import java.time.Instant;

public interface CompanyVisibilityPort {
    void record(UUID companyId, boolean eligible, Instant observedAt);
    default void record(CompanyPort.Company company, Instant observedAt) {
        boolean eligible = "VERIFIED".equals(company.verificationStatus())
                && !"SUSPENDED".equals(company.status());
        record(company.id(), eligible, observedAt);
    }
    default void recordStatus(UUID companyId, String companyStatus, Instant observedAt) {
        record(companyId, !"SUSPENDED".equals(companyStatus), observedAt);
    }
}
