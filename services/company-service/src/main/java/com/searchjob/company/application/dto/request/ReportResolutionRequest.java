package com.searchjob.company.application.dto.request;

import com.searchjob.company.domain.model.ReportStatus;
import com.searchjob.company.domain.model.ReportJobAction;

public record ReportResolutionRequest(

        ReportStatus status,

        String adminNote,
        ReportJobAction action,
        String reason
) {}
