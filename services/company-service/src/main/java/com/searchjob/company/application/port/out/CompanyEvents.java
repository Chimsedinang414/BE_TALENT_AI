package com.searchjob.company.application.port.out;

import com.searchjob.company.domain.model.Company;

public interface CompanyEvents {
    void recordVerification(Company company);
    void recordIndustryDeleted(Long industryId);

    default void recordSuspension(Company company) {}

    default void recordRestoration(Company company) {}
}
