package com.searchjob.chat.adapter.out.http;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.chat.domain.exception.ChatDomainException;
import com.searchjob.chat.domain.exception.ChatErrorCode;
import com.searchjob.chat.domain.port.out.CompanyReportPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.Map;

/**
 * Forwards candidate company reports to {@code company-service} POST /api/v1/reports/companies.
 * Strictly forwards zero message text so administrators never access private chat transcripts.
 */
@Component
public class CompanyReportHttpAdapter implements CompanyReportPort {

    private static final Logger log = LoggerFactory.getLogger(CompanyReportHttpAdapter.class);
    private final RestClient restClient;
    private final ObjectMapper mapper;

    public CompanyReportHttpAdapter(
            RestClient.Builder restClientBuilder,
            ObjectMapper mapper,
            @Value("${chat.upstream.company-service-url}") String baseUrl) {
        this.restClient = restClientBuilder.baseUrl(baseUrl).build();
        this.mapper = mapper;
    }

    @Override
    public SubmissionResult submitCompanyReport(CompanyReportSubmission submission) {
        Map<String, Object> payload = Map.of(
                "targetId", submission.companyId(),
                "targetTitle", submission.companyName(),
                "reason", submission.reason().name(),
                "description", submission.sanitizedMetadataDescription());

        try {
            String responseBody = restClient.post()
                    .uri("/api/v1/reports/companies")
                    .header(HttpHeaders.AUTHORIZATION, submission.bearerToken())
                    .header("X-Correlation-ID", submission.correlationId() == null ? "" : submission.correlationId())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(String.class);

            JsonNode root = mapper.readTree(responseBody);
            JsonNode data = root.has("data") ? root.get("data") : root;
            String reportId = (data != null && data.has("id") && !data.get("id").isNull())
                    ? data.get("id").asText()
                    : null;
            return new SubmissionResult(true, reportId);
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 409) {
                throw new ChatDomainException(ChatErrorCode.REPORT_ALREADY_EXISTS,
                        "Bạn đã gửi báo cáo cho doanh nghiệp này và đang chờ xử lý (nhà tuyển dụng đã được chặn)", ex);
            }
            log.warn("event=company_report_forward_failed status={} companyId={}",
                    ex.getStatusCode().value(), submission.companyId());
            return new SubmissionResult(false, null);
        } catch (Exception ex) {
            log.warn("event=company_report_forward_unavailable companyId={} reason={}",
                    submission.companyId(), ex.getMessage());
            return new SubmissionResult(false, null);
        }
    }
}
