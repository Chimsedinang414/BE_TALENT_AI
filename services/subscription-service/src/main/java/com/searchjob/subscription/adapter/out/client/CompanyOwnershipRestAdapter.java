package com.searchjob.subscription.adapter.out.client;

import com.searchjob.subscription.application.port.out.CompanyOwnershipPort;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

@Component
public class CompanyOwnershipRestAdapter implements CompanyOwnershipPort {
  private final RestClient client;
  private final String token;

  public CompanyOwnershipRestAdapter(
      @Value("${app.services.company-url:${COMPANY_SERVICE_URL:http://localhost:3003}}") String url,
      @Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}") String token) {
    var factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(Duration.ofSeconds(2));
    factory.setReadTimeout(Duration.ofSeconds(3));
    this.client = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    this.token = token;
  }

  @Override
  public UUID requireOwnedCompany(UUID userId) {
    OwnedCompanies response;
    try {
      response =
          client
              .get()
              .uri("/api/v1/internal/companies/owned-by/{userId}", userId)
              .header("X-Service-Token", token)
              .retrieve()
              .body(OwnedCompanies.class);
    } catch (Exception ex) {
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE, "COMPANY_SERVICE_UNAVAILABLE", ex);
    }
    if (response == null
        || response.companyIds() == null
        || response.companyIds().size() != 1
        || response.companyIds().getFirst() == null) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "COMPANY_REQUIRED");
    }
    return response.companyIds().getFirst();
  }

  public record OwnedCompanies(List<UUID> companyIds) {}
}
