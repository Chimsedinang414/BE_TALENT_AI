package com.searchjob.company.application.port.in;

import com.searchjob.company.application.dto.request.CreateReportRequest;
import com.searchjob.company.application.dto.request.ReportResolutionRequest;
import com.searchjob.company.application.dto.response.ReportResponse;
import com.searchjob.company.application.model.PageResult;
import com.searchjob.company.application.model.RequestContext;
import com.searchjob.company.domain.model.ReportStatus;
import com.searchjob.company.domain.model.ReportTargetType;
import java.util.UUID;

public interface UserReportUseCase {
    ReportResponse createReport(UUID reporterUserId,
            ReportTargetType targetType,
            CreateReportRequest request,
            RequestContext servletRequest);
    PageResult<ReportResponse> getMyReports(UUID reporterUserId, int page, int size);
    PageResult<ReportResponse> listReportsForAdmin(ReportTargetType targetType, ReportStatus status, int page, int size);
    ReportResponse getReportById(UUID id);
    ReportResponse resolveReport(UUID id,
            UUID adminId,
            ReportResolutionRequest request,
            RequestContext servletRequest);
}
