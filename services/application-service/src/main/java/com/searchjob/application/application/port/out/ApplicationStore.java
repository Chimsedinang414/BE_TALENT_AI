package com.searchjob.application.application.port.out;

import com.searchjob.application.domain.*;
import com.searchjob.application.application.model.*;
import com.searchjob.application.application.model.Responses.*;
import java.util.*;

public interface ApplicationStore {
    boolean existsByApplicantIdAndJobId(UUID applicantId, UUID jobId);
    boolean existsByJobId(UUID jobId);
    boolean existsByJobIdAndCompanyId(UUID jobId, UUID companyId);
    Optional<JobApplication> findById(UUID id);
    /** Flushes persistence and updates the aggregate's version before audit/event creation. */
    JobApplication saveAndFlush(JobApplication application);
    PageData<ApplicationView> list(UUID applicantId, UUID jobId, UUID companyId, ApplicationStatus status, int page, int size);
    List<History> history(UUID applicationId);
}
