package com.searchjob.jobpostingservice.infrastructure.persistence.adapter;

import com.searchjob.jobpostingservice.application.port.AdminJobCommandStore;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.domain.model.JobPost;
import com.searchjob.jobpostingservice.domain.model.PostStatus;
import com.searchjob.jobpostingservice.infrastructure.persistence.PageMapping;
import com.searchjob.jobpostingservice.infrastructure.persistence.mapper.JobPersistenceMapper;
import com.searchjob.jobpostingservice.infrastructure.persistence.repository.JobPostRepository;
import com.searchjob.jobpostingservice.infrastructure.persistence.repository.JobSpecifications;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

@Component
public class AdminJobPersistenceAdapter implements AdminJobCommandStore {

    private final JobPostRepository repository;
    private final JobPostPersistenceAdapter commandAdapter;

    public AdminJobPersistenceAdapter(
            JobPostRepository repository,
            JobPostPersistenceAdapter commandAdapter) {
        this.repository = repository;
        this.commandAdapter = commandAdapter;
    }

    @Override
    public PageResponse<JobPost> searchAdmin(
            String q,
            UUID companyId,
            PostStatus status,
            boolean includeDeleted,
            int page,
            int size,
            String sortField,
            boolean ascending) {
        var sort = Sort.by(ascending ? Sort.Direction.ASC : Sort.Direction.DESC, sortField)
                .and(Sort.by("jobPostId"));
        var pageable = PageRequest.of(page, size, sort);
        var result = repository.findAll(
                JobSpecifications.adminFilter(q, companyId, status, includeDeleted),
                pageable);
        if (!result.isEmpty()) {
            repository.fetchDetailsByIds(
                    result.map(com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobPost::getJobPostId)
                            .getContent());
        }
        return PageMapping.from(result.map(JobPersistenceMapper::toDomain));
    }

    @Override
    public Optional<JobPost> findById(UUID id) {
        return repository.findById(id).map(JobPersistenceMapper::toDomain);
    }

    @Override
    public Optional<JobPost> findByIdForUpdate(UUID id) {
        return repository.findByIdForUpdate(id).map(JobPersistenceMapper::toDomain);
    }

    @Override
    public JobPost saveAndFlush(JobPost job) {
        return commandAdapter.saveAndFlush(job);
    }
}
