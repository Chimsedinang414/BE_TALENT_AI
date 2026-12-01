package com.searchjob.application.usecase.gateway;

import com.searchjob.application.domain.ApplicationStatus;
import com.searchjob.application.usecase.model.ApplicationReadModel;
import com.searchjob.application.usecase.model.UseCaseResults.*;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Read-side port. Implementations return values, never write-side aggregates. */
public interface ApplicationQueries {
    Optional<ApplicationReadModel> findById(UUID id);
    boolean existsByJobId(UUID jobId);
    boolean existsByJobIdAndCompanyId(UUID jobId, UUID companyId);
    PageData<ApplicationData> list(UUID applicantId, UUID jobId, UUID companyId,
            ApplicationStatus status, int page, int size);
    List<History> history(UUID applicationId);
}
