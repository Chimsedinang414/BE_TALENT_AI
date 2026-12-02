package com.searchjob.company.adapter.out.persistence.repository;

import com.searchjob.company.adapter.out.persistence.entity.UserReport;
import com.searchjob.company.domain.model.ReportStatus;
import com.searchjob.company.domain.model.ReportTargetType;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

@Repository
public interface UserReportRepository extends JpaRepository<UserReport, UUID>, JpaSpecificationExecutor<UserReport> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select r from UserReport r where r.id = :id")
    java.util.Optional<UserReport> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") UUID id);
    Page<UserReport> findByReporterUserIdOrderByCreatedAtDesc(UUID reporterUserId, Pageable pageable);
    boolean existsByReporterUserIdAndTargetTypeAndTargetIdAndStatus(
            UUID reporterUserId, ReportTargetType targetType, String targetId, ReportStatus status
    );
}
