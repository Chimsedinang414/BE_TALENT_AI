package com.searchjob.application.usecase.gateway;

import com.searchjob.application.domain.ApplicationStatus;
import com.searchjob.application.domain.JobApplication;
import com.searchjob.application.usecase.model.UseCaseResults.History;
import com.searchjob.application.usecase.model.UseCaseResults.PageData;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ApplicationStore {
    boolean existsByApplicantIdAndJobId(UUID applicantId, UUID jobId);
    boolean existsByJobId(UUID jobId);
    boolean existsByJobIdAndCompanyId(UUID jobId, UUID companyId);
    Optional<JobApplication> findById(UUID id);
    /** Flushes persistence and updates the aggregate's version before audit/event creation. */
    JobApplication saveAndFlush(JobApplication application);
    PageData<JobApplication> list(UUID applicantId, UUID jobId, UUID companyId, ApplicationStatus status, int page, int size);
    List<History> history(UUID applicationId);
}
