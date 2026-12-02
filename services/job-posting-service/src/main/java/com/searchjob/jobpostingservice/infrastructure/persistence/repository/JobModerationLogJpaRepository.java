package com.searchjob.jobpostingservice.infrastructure.persistence.repository;

import com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobModerationLogJpaEntity;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JobModerationLogJpaRepository extends JpaRepository<JobModerationLogJpaEntity, UUID> {

    java.util.Optional<JobModerationLogJpaEntity> findByReportId(UUID reportId);

    Page<JobModerationLogJpaEntity> findByJobPostId(UUID jobPostId, Pageable pageable);
}
