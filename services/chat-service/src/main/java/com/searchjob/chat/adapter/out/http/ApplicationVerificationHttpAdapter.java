package com.searchjob.chat.adapter.out.http;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.chat.domain.exception.ChatDomainException;
import com.searchjob.chat.domain.exception.ChatErrorCode;
import com.searchjob.chat.domain.model.ApplicationContext;
import com.searchjob.chat.domain.model.ConversationSnapshot;
import com.searchjob.chat.domain.port.out.ApplicationVerificationPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Verifies recruiter access to an application via {@code application-service} GET /api/v1/applications/{id}.
 * Check access on every application-based start, even when reusing a thread.
 */
@Component
public class ApplicationVerificationHttpAdapter implements ApplicationVerificationPort {

    private final RestClient restClient;
    private final ObjectMapper mapper;

    public ApplicationVerificationHttpAdapter(
            RestClient.Builder restClientBuilder,
            ObjectMapper mapper,
            @Value("${chat.upstream.application-service-url}") String baseUrl) {
        this.restClient = restClientBuilder.baseUrl(baseUrl).build();
        this.mapper = mapper;
    }

    @Override
    public ApplicationContext verifyForRecruiter(String applicationId, String bearerToken, String correlationId) {
        try {
            String body = restClient.get()
                    .uri("/api/v1/applications/{id}", applicationId)
                    .header(HttpHeaders.AUTHORIZATION, bearerToken)
                    .header("X-Correlation-ID", correlationId == null ? "" : correlationId)
                    .retrieve()
                    .body(String.class);

            JsonNode root = mapper.readTree(body);
            JsonNode data = root.has("data") ? root.get("data") : root;

            String appId = text(data, "id", "");
            String jobId = text(data, "jobId", "");
            String companyId = text(data, "companyId", "");
            String candidateId = text(data, "applicantId", "");
            String status = text(data, "status", "");

            if (!applicationId.equals(appId) || status.isBlank() || jobId.isBlank() || companyId.isBlank() || candidateId.isBlank()) {
                throw new ChatDomainException(ChatErrorCode.UPSTREAM_UNAVAILABLE,
                        "Phản hồi từ dịch vụ hồ sơ ứng tuyển không đầy đủ");
            }

            JsonNode jobSnap = data.get("jobSnapshot");
            JsonNode candSnap = data.get("applicantSnapshot");
            ConversationSnapshot snapshot = new ConversationSnapshot(
                    text(jobSnap, "title", "Vị trí tuyển dụng"),
                    text(jobSnap, "companyName", "Doanh nghiệp"),
                    nullableText(jobSnap, "companyLogo"),
                    firstNonBlank(text(candSnap, "fullName", ""), text(candSnap, "name", "Ứng viên")),
                    nullableText(candSnap, "avatarUrl"));

            return new ApplicationContext(appId, jobId, companyId, candidateId, status, snapshot);
        } catch (RestClientResponseException ex) {
            throw mapUpstreamStatus(ex.getStatusCode(), ex);
        } catch (ChatDomainException ex) {
            throw ex;
        } catch (RestClientException | java.io.IOException ex) {
            throw new ChatDomainException(ChatErrorCode.UPSTREAM_UNAVAILABLE,
                    "Không thể kết nối dịch vụ hồ sơ ứng tuyển để xác thực quyền chat", ex);
        }
    }

    private static ChatDomainException mapUpstreamStatus(HttpStatusCode status, Exception cause) {
        int code = status.value();
        if (code == 404) {
            return new ChatDomainException(ChatErrorCode.APPLICATION_NOT_FOUND,
                    "Không tìm thấy đơn ứng tuyển hoặc đơn không thuộc công ty của bạn", cause);
        }
        if (code == 401 || code == 403) {
            return new ChatDomainException(ChatErrorCode.CHAT_FORBIDDEN,
                    "Bạn không có quyền mở hội thoại cho đơn ứng tuyển này", cause);
        }
        return new ChatDomainException(ChatErrorCode.UPSTREAM_UNAVAILABLE,
                "Dịch vụ hồ sơ ứng tuyển tạm thời không phản hồi", cause);
    }

    private static String text(JsonNode node, String field, String fallback) {
        if (node != null && node.has(field) && !node.get(field).isNull()) {
            String val = node.get(field).asText();
            return val.isBlank() ? fallback : val;
        }
        return fallback;
    }

    private static String nullableText(JsonNode node, String field) {
        if (node != null && node.has(field) && !node.get(field).isNull()) {
            String val = node.get(field).asText();
            return val.isBlank() ? null : val;
        }
        return null;
    }

    private static String firstNonBlank(String primary, String fallback) {
        return (primary != null && !primary.isBlank()) ? primary : fallback;
    }
}
