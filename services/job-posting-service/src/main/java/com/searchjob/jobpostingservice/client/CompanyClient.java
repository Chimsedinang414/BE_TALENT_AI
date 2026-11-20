package com.searchjob.jobpostingservice.client;

import com.searchjob.jobpostingservice.exception.JobException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@Component
public class CompanyClient {
    private final RestClient client;
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Company(UUID id, String verificationStatus, String name) {
        public Company(UUID id, String verificationStatus) { this(id, verificationStatus, null); }
    }
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CompanyEnvelope(Company data) {}

    public CompanyClient(@Value("${clients.company.base-url}") String baseUrl,
                         @Value("${clients.company.connect-timeout}") Duration connectTimeout,
                         @Value("${clients.company.read-timeout}") Duration readTimeout) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(connectTimeout).build());
        factory.setReadTimeout(readTimeout);
        client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    public Company getOwn(String authorization) {
        try {
            var response = client.get().uri("/api/v1/recruiter/company")
                    .header("Authorization", authorization).retrieve().body(CompanyEnvelope.class);
            if (response == null || response.data() == null || response.data().id() == null) {
                throw new JobException(HttpStatus.SERVICE_UNAVAILABLE, "COMPANY_UNAVAILABLE", "Invalid company response");
            }
            return response.data();
        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();
            if (status == 404) throw new JobException(HttpStatus.NOT_FOUND, "COMPANY_NOT_FOUND", "Recruiter has no company");
            if (status == 401) throw new JobException(HttpStatus.UNAUTHORIZED, "INVALID_TOKEN", "Company Service rejected access token");
            if (status == 403) throw new JobException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Company access denied");
            throw new JobException(HttpStatus.SERVICE_UNAVAILABLE, "COMPANY_UNAVAILABLE", "Company Service unavailable");
        } catch (RestClientException exception) {
            throw new JobException(HttpStatus.SERVICE_UNAVAILABLE, "COMPANY_UNAVAILABLE", "Company Service unavailable");
        }
    }

    public Company getPublic(UUID companyId) {
        try {
            var response = client.get().uri("/api/v1/companies/{id}", companyId)
                    .retrieve().body(CompanyEnvelope.class);
            if (response == null || response.data() == null || !companyId.equals(response.data().id())) {
                throw new JobException(HttpStatus.SERVICE_UNAVAILABLE, "COMPANY_UNAVAILABLE", "Invalid company response");
            }
            return response.data();
        } catch (RestClientException exception) {
            throw new JobException(HttpStatus.SERVICE_UNAVAILABLE, "COMPANY_UNAVAILABLE", "Company Service unavailable");
        }
    }
}
