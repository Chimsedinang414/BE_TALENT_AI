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
import com.searchjob.company.application.port.out.ReportedJobGateway;
import com.searchjob.company.application.port.out.Transactions;
import com.searchjob.company.domain.exception.CompanyException;
import com.searchjob.company.domain.exception.FailureType;
import com.searchjob.company.domain.model.ReportStatus;
import com.searchjob.company.domain.model.ReportTargetType;
import com.searchjob.company.domain.model.UserReport;
import java.time.Instant;
import java.util.UUID;
import java.util.Objects;

public class UserReportService implements UserReportUseCase {

    private final UserReportRepository userReportRepository;
    private final AuditLogWriter auditLogService;
    private final ReportedJobGateway jobs;
    private final Transactions transactions;

    public UserReportService(UserReportRepository userReportRepository, AuditLogWriter auditLogService,
                             ReportedJobGateway jobs, Transactions transactions) {
        this.userReportRepository = userReportRepository;
        this.auditLogService = auditLogService;
        this.jobs = jobs;
        this.transactions = transactions;
    }

    public ReportResponse createReport(
            UUID reporterUserId,
            ReportTargetType targetType,
            CreateReportRequest request,
            RequestContext servletRequest) {

        String trimmedTargetId = request.targetId().trim();
        ReportedJobGateway.Snapshot snapshot = null;
        if (targetType == ReportTargetType.JOB) {
            snapshot = jobs.snapshot(jobId(trimmedTargetId));
            trimmedTargetId = snapshot.jobId().toString();
        }

        boolean alreadyReported = userReportRepository.existsByReporterUserIdAndTargetTypeAndTargetIdAndStatus(
                reporterUserId, targetType, trimmedTargetId, ReportStatus.PENDING)
                || userReportRepository.existsByReporterUserIdAndTargetTypeAndTargetIdAndStatus(
                reporterUserId, targetType, trimmedTargetId, ReportStatus.INVESTIGATING);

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
        if (snapshot != null) {
            report.setTargetTitle(snapshot.title());
            report.setJobSnapshot(snapshot.content());
        }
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

        if (request.status() == null || request.status() == ReportStatus.PENDING) throw invalid("Không thể đặt lại trạng thái PENDING");
        String reason = request.reason() == null ? null : request.reason().strip();
        // Commit the decision before contacting the other service. Timeouts cannot erase it.
        UserReport prepared = transactions.requiresNew(() -> {
            UserReport report = locked(id);
            if (report.getStatus() == ReportStatus.RESOLVED || report.getStatus() == ReportStatus.DISMISSED) {
                if (report.getStatus() == request.status() && report.getAction() == request.action()
                        && Objects.equals(report.getActionReason(), reason)) return report;
                throw conflict("Báo cáo đã kết thúc và không thể thay đổi kết luận");
            }
            if (report.getAction() != null && (request.status() != ReportStatus.RESOLVED
                    || request.action() != report.getAction() || !Objects.equals(reason, report.getActionReason()))) {
                throw conflict("Đang thực hiện kết luận trước đó; hãy thử lại cùng hành động và lý do");
            }
            boolean enforceJob = report.getTargetType() == ReportTargetType.JOB && request.status() == ReportStatus.RESOLVED;
            if (enforceJob) {
                jobId(report.getTargetId());
                if (request.action() == null || reason == null || reason.length() < 5 || reason.length() > 500)
                    throw invalid("Kết luận JOB cần action HIDE/SOFT_DELETE và reason từ 5 đến 500 ký tự");
                if (report.getAction() == null) {
                    report.setAction(request.action());
                    report.setActionReason(reason);
                    report.setActionBy(adminId);
                    report.setAdminNote(request.adminNote() == null ? null : request.adminNote().trim());
                    String oldStatus = report.getStatus().name();
                    report.setStatus(ReportStatus.INVESTIGATING);
                    report = userReportRepository.save(report);
                    audit(report, adminId, "REQUEST_REPORT_ACTION", oldStatus, servletRequest);
                }
                return report;
            }
            if (request.action() != null || reason != null) throw invalid("Chỉ dùng action/reason khi RESOLVED báo cáo JOB");
            String oldStatus = report.getStatus().name();
            report.setStatus(request.status());
            report.setAdminNote(request.adminNote() == null ? null : request.adminNote().trim());
            if (request.status() == ReportStatus.DISMISSED || request.status() == ReportStatus.RESOLVED) {
                report.setResolvedBy(adminId);
                report.setResolvedAt(Instant.now());
            }
            report = userReportRepository.save(report);
            audit(report, adminId, "RESOLVE_REPORT", oldStatus, servletRequest);
            return report;
        });
        if (prepared.getAction() == null || prepared.getStatus() == ReportStatus.RESOLVED) return toResponse(prepared);

        var receipt = jobs.moderate(jobId(prepared.getTargetId()), id, prepared.getActionBy(),
                prepared.getAction(), prepared.getActionReason());
        return transactions.requiresNew(() -> {
            var report = locked(id);
            if (report.getStatus() == ReportStatus.RESOLVED) return toResponse(report);
            if (!id.equals(receipt.reportId()) || !jobId(report.getTargetId()).equals(receipt.jobPostId())
                    || receipt.action() != report.getAction() || !Objects.equals(receipt.reason(), report.getActionReason())
                    || !Objects.equals(receipt.actorId(), report.getActionBy())
                    || receipt.id() == null || receipt.createdAt() == null || receipt.jobSnapshot() == null) {
                throw new CompanyException(FailureType.BAD_GATEWAY, "INVALID_MODERATION_RECEIPT", "Kết quả xử lý tin không hợp lệ");
            }
            report.setModerationLogId(receipt.id());
            report.setModeratedJobSnapshot(receipt.jobSnapshot());
            report.setActionAt(receipt.createdAt());
            report.setStatus(ReportStatus.RESOLVED);
            report.setResolvedBy(receipt.actorId());
            report.setResolvedAt(Instant.now());
            report = userReportRepository.save(report);
            audit(report, receipt.actorId(), "RESOLVE_REPORT", ReportStatus.INVESTIGATING.name(), servletRequest);
            return toResponse(report);
        });
    }

    private UserReport locked(UUID id) {
        return userReportRepository.findByIdForUpdate(id).orElseThrow(() ->
                new CompanyException(FailureType.NOT_FOUND, "REPORT_NOT_FOUND", "Không tìm thấy báo cáo"));
    }

    private static UUID jobId(String value) {
        try { return UUID.fromString(value); }
        catch (IllegalArgumentException e) { throw invalid("ID tin tuyển dụng phải là UUID hợp lệ"); }
    }

    private static CompanyException invalid(String message) {
        return new CompanyException(FailureType.BAD_REQUEST, "VALIDATION_FAILED", message);
    }

    private static CompanyException conflict(String message) {
        return new CompanyException(FailureType.CONFLICT, "REPORT_ACTION_CONFLICT", message);
    }

    private void audit(UserReport report, UUID actor, String action, String oldStatus, RequestContext context) {
        auditLogService.record(actor, "ROLE_ADMIN", action, "USER_REPORT", report.getId().toString(),
                report.getActionReason() != null ? report.getActionReason() : report.getAdminNote(),
                oldStatus, report.getStatus().name(), context);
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
                r.getUpdatedAt(),
                r.getAction(), r.getActionReason(), r.getActionBy(), r.getModerationLogId(),
                r.getActionAt(), r.getJobSnapshot(), r.getModeratedJobSnapshot()
        );
    }
}
