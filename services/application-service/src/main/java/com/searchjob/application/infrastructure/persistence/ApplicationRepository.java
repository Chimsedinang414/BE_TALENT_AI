package com.searchjob.application.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface ApplicationRepository extends JpaRepository<JobApplicationEntity, UUID> {
    boolean existsByApplicantIdAndJobId(UUID applicantId, UUID jobId);
}
