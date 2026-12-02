package com.searchjob.company.configuration.usecase;

import com.searchjob.company.application.dto.request.CreateReportRequest;
import com.searchjob.company.application.dto.request.ReportResolutionRequest;
import com.searchjob.company.application.dto.response.ReportResponse;
import com.searchjob.company.application.model.PageResult;
import com.searchjob.company.application.model.RequestContext;
import com.searchjob.company.application.port.out.AuditLogWriter;
import com.searchjob.company.application.port.out.UserReportRepository;
import com.searchjob.company.application.port.out.ReportedJobGateway;
import com.searchjob.company.application.port.out.Transactions;
import com.searchjob.company.application.service.UserReportService;
import com.searchjob.company.domain.model.ReportStatus;
import com.searchjob.company.domain.model.ReportTargetType;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Applies framework policies at the composition boundary; the use case stays framework-free. */
@Service("userReportService")
@Transactional(readOnly = true)
public class SpringUserReportService extends UserReportService {
    public SpringUserReportService(UserReportRepository userReportRepository, AuditLogWriter auditLogService, ReportedJobGateway jobs, Transactions transactions) {
        super(userReportRepository, auditLogService, jobs, transactions);
    }

    @Override
    @Transactional
    public ReportResponse createReport(UUID reporterUserId,
            ReportTargetType targetType,
            CreateReportRequest request,
            RequestContext servletRequest) {
        return super.createReport(reporterUserId, targetType, request, servletRequest);
    }

    @Override
    public PageResult<ReportResponse> getMyReports(UUID reporterUserId, int page, int size) {
        return super.getMyReports(reporterUserId, page, size);
    }

    @Override
    public PageResult<ReportResponse> listReportsForAdmin(ReportTargetType targetType, ReportStatus status, int page, int size) {
        return super.listReportsForAdmin(targetType, status, page, size);
    }

    @Override
    public ReportResponse getReportById(UUID id) {
        return super.getReportById(id);
    }

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    public ReportResponse resolveReport(UUID id,
            UUID adminId,
            ReportResolutionRequest request,
            RequestContext servletRequest) {
        return super.resolveReport(id, adminId, request, servletRequest);
    }
}
