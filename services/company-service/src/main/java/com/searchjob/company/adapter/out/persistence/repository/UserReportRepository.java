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
    Page<UserReport> findByReporterUserIdOrderByCreatedAtDesc(UUID reporterUserId, Pageable pageable);
    boolean existsByReporterUserIdAndTargetTypeAndTargetIdAndStatus(
            UUID reporterUserId, ReportTargetType targetType, String targetId, ReportStatus status
    );
}
