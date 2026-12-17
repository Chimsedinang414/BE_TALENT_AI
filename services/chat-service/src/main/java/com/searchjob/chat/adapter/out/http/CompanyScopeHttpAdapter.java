package com.searchjob.chat.adapter.out.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.chat.domain.exception.ChatDomainException;
import com.searchjob.chat.domain.exception.ChatErrorCode;
import com.searchjob.chat.domain.port.out.CompanyScopePort;
import com.searchjob.chat.security.ChatPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Component
public class CompanyScopeHttpAdapter implements CompanyScopePort {
    private final RestClient companies;
    private final ObjectMapper mapper;
    private final HttpServletRequest request;

    public CompanyScopeHttpAdapter(RestClient.Builder builder, ObjectMapper mapper, HttpServletRequest request,
                                  @Value("${chat.upstream.company-service-url}") String url) {
        this.companies = builder.clone().baseUrl(url).build();
        this.mapper = mapper;
        this.request = request;
    }

    @Override
    public String companyFor(String userId) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof ChatPrincipal viewer)
                || !viewer.userId().equals(userId)) throw forbidden();
        if (!viewer.isRecruiter()) {
            if (!viewer.isCandidate()) throw forbidden();
            return null;
        }
        try {
            String body = companies.get().uri("/api/v1/recruiter/company")
                    .header("Authorization", request.getHeader("Authorization")).retrieve().body(String.class);
            if (body == null) throw forbidden();
            String company = mapper.readTree(body).path("data").path("id").asText("");
            if (company.isBlank()) throw forbidden();
            return company;
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().is4xxClientError()) throw forbidden();
            throw unavailable();
        } catch (java.io.IOException | org.springframework.web.client.RestClientException ex) {
            throw unavailable();
        }
    }

    private ChatDomainException forbidden() {
        return new ChatDomainException(ChatErrorCode.CHAT_FORBIDDEN, "Không có quyền truy cập hộp thư");
    }

    private ChatDomainException unavailable() {
        return new ChatDomainException(ChatErrorCode.UPSTREAM_UNAVAILABLE, "Chưa thể xác minh doanh nghiệp");
    }
}
