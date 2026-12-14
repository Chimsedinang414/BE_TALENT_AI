package com.searchjob.chat.domain.port.out;

import com.searchjob.chat.domain.model.ReportReason;

/**
 * Outbound port to submit zero-message-content company violation reports to company-service.
 */
public interface CompanyReportPort {

    SubmissionResult submitCompanyReport(CompanyReportSubmission submission);

    record CompanyReportSubmission(
            String bearerToken,
            String companyId,
            String companyName,
            ReportReason reason,
            String sanitizedMetadataDescription,
            String correlationId
    ) {}

    record SubmissionResult(boolean forwarded, String reportId) {}
}
