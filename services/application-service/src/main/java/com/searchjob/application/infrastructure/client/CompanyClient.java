package com.searchjob.application.infrastructure.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.searchjob.application.domain.ApplicationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;

@Component
public class CompanyClient {
    @JsonIgnoreProperties(ignoreUnknown = true) public record Company(UUID id) {}
    @JsonIgnoreProperties(ignoreUnknown = true) public record CompanyEnvelope(Company data) {}
    private final RestClient companies;

    public CompanyClient(@Value("${clients.company-url}") String companyUrl) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(3));
        companies = RestClient.builder().baseUrl(companyUrl).requestFactory(factory).build();
    }

    public UUID ownCompany(String bearer) {
        try {
            var body = companies.get().uri("/api/v1/recruiter/company").header("Authorization", bearer).retrieve().body(CompanyEnvelope.class);
            if (body == null || body.data() == null || body.data().id() == null) throw ApplicationException.unavailable("Company Service");
            return body.data().id();
        } catch (RestClientResponseException e) {
            throw switch (e.getStatusCode().value()) {
                case 404 -> new ApplicationException(ApplicationException.Kind.NOT_FOUND, "COMPANY_NOT_FOUND", "Recruiter has no company");
                case 401 -> new ApplicationException(ApplicationException.Kind.UNAUTHENTICATED, "INVALID_TOKEN", "Dependency rejected access token");
                case 403 -> new ApplicationException(ApplicationException.Kind.FORBIDDEN, "FORBIDDEN", "Dependency denied access");
                default -> ApplicationException.unavailable("Company Service");
            };
        } catch (RestClientException e) { throw ApplicationException.unavailable("Company Service"); }
    }
}
