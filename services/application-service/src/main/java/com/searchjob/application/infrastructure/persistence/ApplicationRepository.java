package com.searchjob.application.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import java.util.UUID;

public interface ApplicationRepository extends JpaRepository<JobApplicationEntity, UUID>, JpaSpecificationExecutor<JobApplicationEntity> {
    boolean existsByApplicantIdAndJobId(UUID applicantId, UUID jobId);
    boolean existsByJobId(UUID jobId);
    boolean existsByJobIdAndCompanyId(UUID jobId, UUID companyId);
}
