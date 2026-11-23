package com.searchjob.company.service;

import com.searchjob.company.dto.request.CreateReportRequest;
import com.searchjob.company.dto.request.ReportResolutionRequest;
import com.searchjob.company.dto.response.ReportResponse;
import com.searchjob.company.entity.ReportStatus;
import com.searchjob.company.entity.ReportTargetType;
import com.searchjob.company.entity.UserReport;
import com.searchjob.company.exception.CompanyException;
import com.searchjob.company.repository.UserReportRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class UserReportService {

    private final UserReportRepository userReportRepository;
    private final AuditLogService auditLogService;

    public UserReportService(UserReportRepository userReportRepository, AuditLogService auditLogService) {
        this.userReportRepository = userReportRepository;
        this.auditLogService = auditLogService;
    }

    @Transactional
    public ReportResponse createReport(
            UUID reporterUserId,
            ReportTargetType targetType,
            CreateReportRequest request,
            HttpServletRequest servletRequest) {

        String trimmedTargetId = request.targetId().trim();

        boolean alreadyReported = userReportRepository.existsByReporterUserIdAndTargetTypeAndTargetIdAndStatus(
                reporterUserId, targetType, trimmedTargetId, ReportStatus.PENDING
        );

        if (alreadyReported) {
            throw new CompanyException(
                    HttpStatus.CONFLICT,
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

    public Page<ReportResponse> getMyReports(UUID reporterUserId, int page, int size) {
        Pageable pageable = PageRequest.of(page, size);
        return userReportRepository.findByReporterUserIdOrderByCreatedAtDesc(reporterUserId, pageable)
                .map(this::toResponse);
    }

    public Page<ReportResponse> listReportsForAdmin(ReportTargetType targetType, ReportStatus status, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Specification<UserReport> spec = (root, query, cb) -> cb.conjunction();

        if (targetType != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("targetType"), targetType));
        }
        if (status != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }

        return userReportRepository.findAll(spec, pageable).map(this::toResponse);
    }

    public ReportResponse getReportById(UUID id) {
        UserReport report = userReportRepository.findById(id)
                .orElseThrow(() -> new CompanyException(HttpStatus.NOT_FOUND, "REPORT_NOT_FOUND", "Không tìm thấy báo cáo"));
        return toResponse(report);
    }

    @Transactional
    public ReportResponse resolveReport(
            UUID id,
            UUID adminId,
            ReportResolutionRequest request,
            HttpServletRequest servletRequest) {

        UserReport report = userReportRepository.findById(id)
                .orElseThrow(() -> new CompanyException(HttpStatus.NOT_FOUND, "REPORT_NOT_FOUND", "Không tìm thấy báo cáo"));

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
