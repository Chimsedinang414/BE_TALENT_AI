package com.searchjob.company.application.service;

import com.searchjob.company.application.dto.request.CreateReportRequest;
import com.searchjob.company.application.dto.request.ReportResolutionRequest;
import com.searchjob.company.application.dto.response.ReportResponse;
import com.searchjob.company.application.model.PageQuery;
import com.searchjob.company.application.model.PageResult;
import com.searchjob.company.application.model.RequestContext;
import com.searchjob.company.application.port.in.UserReportUseCase;
import com.searchjob.company.application.port.out.AuditLogWriter;
import com.searchjob.company.application.port.out.UserReportRepository;
import com.searchjob.company.domain.exception.CompanyException;
import com.searchjob.company.domain.exception.FailureType;
import com.searchjob.company.domain.model.ReportStatus;
import com.searchjob.company.domain.model.ReportTargetType;
import com.searchjob.company.domain.model.UserReport;
import java.time.Instant;
import java.util.UUID;

public class UserReportService implements UserReportUseCase {

    private final UserReportRepository userReportRepository;
    private final AuditLogWriter auditLogService;

    public UserReportService(UserReportRepository userReportRepository, AuditLogWriter auditLogService) {
        this.userReportRepository = userReportRepository;
        this.auditLogService = auditLogService;
    }

    public ReportResponse createReport(
            UUID reporterUserId,
            ReportTargetType targetType,
            CreateReportRequest request,
            RequestContext servletRequest) {

        String trimmedTargetId = request.targetId().trim();

        boolean alreadyReported = userReportRepository.existsByReporterUserIdAndTargetTypeAndTargetIdAndStatus(
                reporterUserId, targetType, trimmedTargetId, ReportStatus.PENDING
        );

        if (alreadyReported) {
            throw new CompanyException(
                    FailureType.CONFLICT,
                    "REPORT_ALREADY_SUBMITTED",
                    "Bạn đã gửi một báo cáo cho đối tượng này và đang trong quá trình xử lý"
            );
        }

        UserReport report = new UserReport();
        report.setReporterUserId(reporterUserId);
        report.setTargetType(targetType);
        report.setTargetId(trimmedTargetId);
        report.setTargetTitle(request.targetTitle() != null ? request.targetTitle().trim() : null);
        report.setReason(request.reason());
        report.setDescription(request.description().trim());
        report.setEvidenceUrl(request.evidenceUrl() != null ? request.evidenceUrl().trim() : null);
        report.setStatus(ReportStatus.PENDING);

        UserReport saved = userReportRepository.save(report);

        auditLogService.record(
                reporterUserId,
                "USER",
                "CREATE_REPORT",
                "USER_REPORT",
                saved.getId().toString(),
                "Người dùng gửi báo cáo " + targetType + " ID=" + trimmedTargetId + " vì lý do: " + request.reason(),
                null,
                saved.getReason().name(),
                servletRequest
        );

        return toResponse(saved);
    }

    public PageResult<ReportResponse> getMyReports(UUID reporterUserId, int page, int size) {
        PageQuery pageable = PageQuery.of(page, size);
        return userReportRepository.findByReporterUserIdOrderByCreatedAtDesc(reporterUserId, pageable)
                .map(this::toResponse);
    }

    public PageResult<ReportResponse> listReportsForAdmin(ReportTargetType targetType, ReportStatus status, int page, int size) {
        PageQuery pageable = PageQuery.of(page, size, "-createdAt");
        return userReportRepository.search(targetType, status, pageable).map(this::toResponse);
    }

    public ReportResponse getReportById(UUID id) {
        UserReport report = userReportRepository.findById(id)
                .orElseThrow(() -> new CompanyException(FailureType.NOT_FOUND, "REPORT_NOT_FOUND", "Không tìm thấy báo cáo"));
        return toResponse(report);
    }

    public ReportResponse resolveReport(
            UUID id,
            UUID adminId,
            ReportResolutionRequest request,
            RequestContext servletRequest) {

        UserReport report = userReportRepository.findById(id)
                .orElseThrow(() -> new CompanyException(FailureType.NOT_FOUND, "REPORT_NOT_FOUND", "Không tìm thấy báo cáo"));

        String oldStatus = report.getStatus().name();
        report.setStatus(request.status());
        report.setAdminNote(request.adminNote() != null ? request.adminNote().trim() : null);
        report.setResolvedBy(adminId);
        report.setResolvedAt(Instant.now());

        UserReport saved = userReportRepository.save(report);

        auditLogService.record(
                adminId,
                "ROLE_ADMIN",
                "RESOLVE_REPORT",
                "USER_REPORT",
                id.toString(),
                "Admin xử lý báo cáo vi phạm (" + report.getTargetType() + " ID=" + report.getTargetId() + ") -> " + request.status(),
                oldStatus,
                request.status().name(),
                servletRequest
        );

        return toResponse(saved);
    }

    private ReportResponse toResponse(UserReport r) {
        return new ReportResponse(
                r.getId(),
                r.getReporterUserId(),
                r.getTargetType(),
                r.getTargetId(),
                r.getTargetTitle(),
                r.getReason(),
                r.getDescription(),
                r.getEvidenceUrl(),
                r.getStatus(),
                r.getAdminNote(),
                r.getResolvedBy(),
                r.getResolvedAt(),
                r.getCreatedAt(),
                r.getUpdatedAt()
        );
    }
}
