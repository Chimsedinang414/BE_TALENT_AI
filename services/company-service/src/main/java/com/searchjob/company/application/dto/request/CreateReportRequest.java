package com.searchjob.company.application.dto.request;

import com.searchjob.company.domain.model.ReportReason;

public record CreateReportRequest(

        String targetId,

        String targetTitle,

        ReportReason reason,

        String description,

        String evidenceUrl
) {}
