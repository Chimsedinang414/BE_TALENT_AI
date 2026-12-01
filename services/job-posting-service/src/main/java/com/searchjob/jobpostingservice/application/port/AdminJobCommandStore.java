package com.searchjob.jobpostingservice.application.port;

import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.domain.model.JobPost;
import com.searchjob.jobpostingservice.domain.model.PostStatus;
import java.util.Optional;
import java.util.UUID;

public interface AdminJobCommandStore {

    PageResponse<JobPost> searchAdmin(
            String q,
            UUID companyId,
            PostStatus status,
            boolean includeDeleted,
            int page,
            int size,
            String sortField,
            boolean ascending);

    Optional<JobPost> findById(UUID id);

    default Optional<JobPost> findByIdForUpdate(UUID id) {
        return findById(id);
    }

    JobPost saveAndFlush(JobPost job);
}
