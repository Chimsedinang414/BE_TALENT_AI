package com.searchjob.company.application.port.out;

import com.searchjob.company.application.model.PageQuery;
import com.searchjob.company.application.model.PageResult;
import com.searchjob.company.domain.model.ReportStatus;
import com.searchjob.company.domain.model.ReportTargetType;
import com.searchjob.company.domain.model.UserReport;
import java.util.Optional;
import java.util.UUID;

public interface UserReportRepository {
    Optional<UserReport> findById(UUID id);
    Optional<UserReport> findByIdForUpdate(UUID id);
    UserReport save(UserReport report);
    PageResult<UserReport> findByReporterUserIdOrderByCreatedAtDesc(UUID userId, PageQuery query);
    boolean existsByReporterUserIdAndTargetTypeAndTargetIdAndStatus(UUID userId, ReportTargetType targetType, String targetId, ReportStatus status);
    PageResult<UserReport> search(ReportTargetType targetType, ReportStatus status, PageQuery query);
}
