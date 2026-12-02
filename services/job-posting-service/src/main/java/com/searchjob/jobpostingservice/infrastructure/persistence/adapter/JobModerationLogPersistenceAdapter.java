package com.searchjob.jobpostingservice.infrastructure.persistence.adapter;

import com.searchjob.jobpostingservice.application.port.JobModerationLogStore;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.domain.model.JobModerationLog;
import com.searchjob.jobpostingservice.infrastructure.persistence.PageMapping;
import com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobModerationLogJpaEntity;
import com.searchjob.jobpostingservice.infrastructure.persistence.repository.JobModerationLogJpaRepository;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

@Component
public class JobModerationLogPersistenceAdapter implements JobModerationLogStore {

    private final JobModerationLogJpaRepository repository;

    public JobModerationLogPersistenceAdapter(JobModerationLogJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    public JobModerationLog save(JobModerationLog log) {
        var entity = new JobModerationLogJpaEntity();
        entity.setId(log.id());
        entity.setJobPostId(log.jobPostId());
        entity.setActorId(log.actorId());
        entity.setAction(log.action());
        entity.setReason(log.reason());
        entity.setOldStatus(log.oldStatus());
        entity.setNewStatus(log.newStatus());
        entity.setCreatedAt(log.createdAt());
        entity.setReportId(log.reportId());
        entity.setJobSnapshot(log.jobSnapshot());
        return toDomain(repository.saveAndFlush(entity));
    }

    @Override
    public java.util.Optional<JobModerationLog> findByReportId(UUID reportId) {
        return repository.findByReportId(reportId).map(this::toDomain);
    }

    @Override
    public PageResponse<JobModerationLog> findByJobPostId(UUID jobPostId, int page, int size) {
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        return PageMapping.from(repository.findByJobPostId(jobPostId, pageable).map(this::toDomain));
    }

    private JobModerationLog toDomain(JobModerationLogJpaEntity entity) {
        return new JobModerationLog(
                entity.getId(),
                entity.getJobPostId(),
                entity.getActorId(),
                entity.getAction(),
                entity.getReason(),
                entity.getOldStatus(),
                entity.getNewStatus(),
                entity.getCreatedAt(),
                entity.getReportId(),
                entity.getJobSnapshot()
        );
    }
}
