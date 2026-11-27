package com.searchjob.jobpostingservice.application.port;

import com.searchjob.jobpostingservice.domain.model.*;
import com.searchjob.jobpostingservice.application.command.*;
import java.util.*;
import java.time.Instant;

public interface CompanyVisibilityPort {
    void record(UUID companyId, boolean eligible, Instant observedAt);
    default void record(CompanyPort.Company company, Instant observedAt) {
        record(company.id(), "VERIFIED".equals(company.verificationStatus()), observedAt);
    }
}
