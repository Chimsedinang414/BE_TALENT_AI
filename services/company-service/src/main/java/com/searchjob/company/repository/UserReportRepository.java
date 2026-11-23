package com.searchjob.company.repository;

import com.searchjob.company.entity.ReportReason;
import com.searchjob.company.entity.ReportStatus;
import com.searchjob.company.entity.ReportTargetType;
import com.searchjob.company.entity.UserReport;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface UserReportRepository extends JpaRepository<UserReport, UUID>, JpaSpecificationExecutor<UserReport> {
    Page<UserReport> findByReporterUserIdOrderByCreatedAtDesc(UUID reporterUserId, Pageable pageable);
    boolean existsByReporterUserIdAndTargetTypeAndTargetIdAndStatus(
            UUID reporterUserId, ReportTargetType targetType, String targetId, ReportStatus status
    );
}
