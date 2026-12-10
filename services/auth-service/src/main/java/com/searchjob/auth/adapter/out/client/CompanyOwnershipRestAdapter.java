package com.searchjob.auth.adapter.out.client;

import com.searchjob.auth.application.port.in.OwnedCompanySummary;
import com.searchjob.auth.application.port.out.CompanyOwnershipPort;
import com.searchjob.auth.domain.exception.AuthDomainStatus;
import com.searchjob.auth.domain.exception.AuthException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.UUID;

/** HTTP adapter querying company-service internal ownership endpoint with a 2s timeout. */
@Component
public class CompanyOwnershipRestAdapter implements CompanyOwnershipPort {

    private static final Logger log = LoggerFactory.getLogger(CompanyOwnershipRestAdapter.class);
    private static final int TIMEOUT_MS = 2000;

    private final RestClient restClient;
    private final String internalServiceToken;

    public CompanyOwnershipRestAdapter(
            @Value("${app.services.company-url:http://localhost:3003}") String companyServiceUrl,
            @Value("${app.internal.service-token:}") String internalServiceToken) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(TIMEOUT_MS);
        requestFactory.setReadTimeout(TIMEOUT_MS);
        this.restClient = RestClient.builder()
                .baseUrl(companyServiceUrl)
                .requestFactory(requestFactory)
                .build();
        this.internalServiceToken = internalServiceToken;
    }

    @Override
    public List<UUID> getOwnedCompanyIds(UUID userId) {
        OwnedCompaniesResponse response = fetchOwnedCompaniesResponse(userId);
        if (response != null && response.companyIds() != null) {
            return response.companyIds();
        }
        if (response != null && response.companies() != null) {
            return response.companies().stream().map(OwnedCompanySummary::id).toList();
        }
        return List.of();
    }

    @Override
    public List<OwnedCompanySummary> getOwnedCompanies(UUID userId) {
        OwnedCompaniesResponse response = fetchOwnedCompaniesResponse(userId);
        if (response == null) {
            return List.of();
        }
        if (response.companies() != null) {
            return response.companies();
        }
        if (response.companyIds() != null) {
            return response.companyIds().stream()
                    .map(id -> new OwnedCompanySummary(id, null, null, null))
                    .toList();
        }
        return List.of();
    }

    private OwnedCompaniesResponse fetchOwnedCompaniesResponse(UUID userId) {
        try {
            RestClient.RequestHeadersSpec<?> request = restClient.get()
                    .uri("/api/v1/internal/companies/owned-by/{userId}", userId);
            if (internalServiceToken != null && !internalServiceToken.isBlank()) {
                request = request.header("X-Service-Token", internalServiceToken);
            }
            return request.retrieve()
                    .body(new ParameterizedTypeReference<>() {});
        } catch (Exception ex) {
            log.error("[CompanyOwnership] Failed to query company-service for userId={}: {}", userId, ex.getMessage());
            throw new AuthException(
                    "UPSTREAM_UNAVAILABLE",
                    "Unable to verify company ownership with company-service",
                    AuthDomainStatus.SERVICE_UNAVAILABLE);
        }
    }

    public record OwnedCompaniesResponse(List<UUID> companyIds, List<OwnedCompanySummary> companies) {}
}
