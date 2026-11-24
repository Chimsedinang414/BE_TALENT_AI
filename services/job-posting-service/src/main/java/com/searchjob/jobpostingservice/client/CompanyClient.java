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
import java.util.List;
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

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Industry(Long id, String name) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record IndustryEnvelope(Industry data) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record IndustriesEnvelope(List<Industry> data) {}

    public Industry getIndustry(Long id) {
        try {
            var response = client.get().uri("/api/v1/industries/{id}", id)
                    .retrieve().body(IndustryEnvelope.class);
            if (response == null || response.data() == null || !id.equals(response.data().id())
                    || response.data().name() == null) {
                throw unavailableIndustry();
            }
            return response.data();
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 404) {
                throw new JobException(HttpStatus.BAD_REQUEST, "INDUSTRY_NOT_FOUND", "Industry does not exist", "industryId");
            }
            throw unavailableIndustry();
        } catch (RestClientException exception) {
            throw unavailableIndustry();
        }
    }

    public List<Industry> getIndustries() {
        try {
            var response = client.get().uri("/api/v1/industries").retrieve().body(IndustriesEnvelope.class);
            if (response == null || response.data() == null || response.data().stream()
                    .anyMatch(i -> i == null || i.id() == null || i.name() == null)) throw unavailableIndustry();
            return response.data();
        } catch (RestClientException exception) {
            throw unavailableIndustry();
        }
    }

    private static JobException unavailableIndustry() {
        return new JobException(HttpStatus.SERVICE_UNAVAILABLE, "COMPANY_UNAVAILABLE", "Company Service unavailable");
    }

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
