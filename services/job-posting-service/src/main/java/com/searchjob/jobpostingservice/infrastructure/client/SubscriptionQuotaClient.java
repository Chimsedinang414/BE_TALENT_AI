package com.searchjob.jobpostingservice.infrastructure.client;

import static com.searchjob.jobpostingservice.application.exception.JobException.FailureType.*;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.searchjob.jobpostingservice.application.exception.JobException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class SubscriptionQuotaClient
    implements com.searchjob.jobpostingservice.application.port.JobPostingQuotaPort {
  private static final String CONSUME_PATH = "/api/v1/internal/subscriptions/usage/consume";
  private final RestClient client;
  private final String internalSecret;

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record ConsumeRequest(UUID userId, String featureKey, int quantity, UUID referenceId) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record ConsumeResponse(boolean allowed, String featureKey) {}

  public SubscriptionQuotaClient(
      @Value("${clients.subscription.base-url}") String baseUrl,
      @Value("${clients.subscription.connect-timeout}") Duration connectTimeout,
      @Value("${clients.subscription.read-timeout}") Duration readTimeout,
      @Value("${clients.subscription.internal-secret}") String internalSecret) {
    var factory =
        new JdkClientHttpRequestFactory(
            HttpClient.newBuilder().connectTimeout(connectTimeout).build());
    factory.setReadTimeout(readTimeout);
    client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    this.internalSecret = internalSecret;
  }

  @Override
  public void consumePost(UUID userId, UUID jobId) {
    if (userId == null || jobId == null) {
      throw new IllegalArgumentException("User and job IDs are required to consume post quota");
    }
    try {
      var response =
          client
              .post()
              .uri(CONSUME_PATH)
              .header("X-Internal-Secret", internalSecret)
              .body(new ConsumeRequest(userId, "MAX_POSTS", 1, jobId))
              .retrieve()
              .body(ConsumeResponse.class);
      if (response == null || !response.allowed() || !"MAX_POSTS".equals(response.featureKey())) {
        throw unavailable();
      }
    } catch (RestClientResponseException exception) {
      if (exception.getStatusCode().value() == 403) {
        throw new JobException(
            FORBIDDEN, "QUOTA_EXCEEDED", "The active subscription has no job posting quota left");
      }
      throw unavailable();
    } catch (RestClientException exception) {
      throw unavailable();
    }
  }

  private static JobException unavailable() {
    return new JobException(
        UNAVAILABLE, "SUBSCRIPTION_UNAVAILABLE", "Subscription Service unavailable");
  }
}
