package com.searchjob.application.usecase.gateway;

import com.searchjob.application.domain.JobApplication;
import java.util.Optional;
import java.util.UUID;

/** Command-side persistence, including reads needed to enforce write invariants. */
public interface ApplicationCommandStore {
    boolean existsByApplicantIdAndJobId(UUID applicantId, UUID jobId);
    Optional<JobApplication> findById(UUID id);
    /** Flushes persistence and updates the aggregate's version before audit/event creation. */
    JobApplication saveAndFlush(JobApplication application);
}
