package com.searchjob.company.adapter.out.job;

import com.searchjob.company.application.port.out.ReportedJobGateway;
import com.searchjob.company.domain.exception.*;
import com.searchjob.company.domain.model.ReportJobAction;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class HttpReportedJobGateway implements ReportedJobGateway {
    private final ObjectMapper mapper;
    private final HttpClient http;
    private final String baseUrl, token;
    private final Duration timeout;

    public HttpReportedJobGateway(ObjectMapper mapper,
            @Value("${clients.jobs.base-url:http://localhost:3004}") String baseUrl,
            @Value("${clients.jobs.service-token:}") String token,
            @Value("${clients.jobs.timeout:PT5S}") Duration timeout) {
        this.mapper = mapper;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.token = token;
        this.timeout = timeout;
        this.http = HttpClient.newBuilder().connectTimeout(timeout).build();
    }

    @Override
    public Snapshot snapshot(UUID jobId) {
        var result = request(jobId, "snapshot", null, Snapshot.class);
        if (result == null || !jobId.equals(result.jobId()) || result.content() == null || result.content().isBlank()) throw unavailable();
        return result;
    }

    @Override
    public Receipt moderate(UUID jobId, UUID reportId, UUID actorId, ReportJobAction action, String reason) {
        var result = request(jobId, "moderate", Map.of("reportId", reportId, "actorId", actorId,
                "action", action, "reason", reason), Receipt.class);
        if (result == null || result.id() == null || !jobId.equals(result.jobPostId()) || !reportId.equals(result.reportId())
                || action != result.action() || !reason.equals(result.reason()) || result.actorId() == null
                || result.createdAt() == null || result.jobSnapshot() == null) throw unavailable();
        return result;
    }

    private <T> T request(UUID jobId, String operation, Object body, Class<T> type) {
        if (token.isBlank()) throw unavailable();
        try {
            var builder = HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/internal/report-jobs/" + jobId + "/" + operation))
                    .timeout(timeout).header("X-Report-Service-Token", token).header("Content-Type", "application/json");
            if (body == null) builder.GET();
            else builder.POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)));
            var response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 404) throw new CompanyException(FailureType.NOT_FOUND,
                    "JOB_NOT_FOUND", "Không tìm thấy tin tuyển dụng có thể báo cáo");
            if (response.statusCode() == 409) throw new CompanyException(FailureType.CONFLICT,
                    "REPORT_ACTION_CONFLICT", "Báo cáo đã có kết luận xử lý khác; hãy gửi lại kết luận ban đầu");
            if (response.statusCode() / 100 != 2) throw unavailable();
            return mapper.readerFor(type).without(tools.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .readValue(response.body());
        } catch (CompanyException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (Exception e) {
            throw unavailable();
        }
    }

    private static CompanyException unavailable() {
        return new CompanyException(FailureType.SERVICE_UNAVAILABLE, "JOB_MODERATION_UNAVAILABLE",
                "Chưa xác nhận được kết quả xử lý tin tuyển dụng; báo cáo chưa được đánh dấu hoàn tất. Vui lòng thử lại cùng kết luận.");
    }
}
