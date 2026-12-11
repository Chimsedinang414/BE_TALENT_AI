package com.searchjob.application.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface ApplicationRepository extends JpaRepository<JobApplicationEntity, UUID> {
    boolean existsByApplicantIdAndJobId(UUID applicantId, UUID jobId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select a from JobApplicationEntity a where a.id = :id")
    @org.springframework.transaction.annotation.Transactional
    java.util.Optional<JobApplicationEntity> findForUpdate(@org.springframework.data.repository.query.Param("id") UUID id);
}
