package com.searchjob.jobpostingservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.searchjob.jobpostingservice.application.exception.JobException;
import com.searchjob.jobpostingservice.infrastructure.client.SubscriptionQuotaClient;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class SubscriptionQuotaClientTests {
  @Test
  void sendsAuthenticatedIdempotentPostQuotaRequestAndMapsDenial() throws Exception {
    AtomicInteger status = new AtomicInteger(200);
    AtomicReference<String> body = new AtomicReference<>();
    AtomicReference<String> secret = new AtomicReference<>();
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/api/v1/internal/subscriptions/usage/consume",
        exchange -> {
          body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
          secret.set(exchange.getRequestHeaders().getFirst("X-Internal-Secret"));
          byte[] response =
              (status.get() == 200
                      ? "{\"allowed\":true,\"featureKey\":\"MAX_POSTS\"}"
                      : "{\"error\":{\"code\":\"QUOTA_EXCEEDED\"}}")
                  .getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(status.get(), response.length);
          try (var output = exchange.getResponseBody()) {
            output.write(response);
          }
        });
    server.start();
    try {
      var client =
          new SubscriptionQuotaClient(
              "http://127.0.0.1:" + server.getAddress().getPort(),
              Duration.ofSeconds(2),
              Duration.ofSeconds(2),
              "internal-test-secret");
      UUID userId = UUID.randomUUID();
      UUID jobId = UUID.randomUUID();

      client.consumePost(userId, jobId);

      assertThat(secret.get()).isEqualTo("internal-test-secret");
      assertThat(body.get())
          .contains("\"userId\":\"" + userId + "\"")
          .contains("\"featureKey\":\"MAX_POSTS\"")
          .contains("\"quantity\":1")
          .contains("\"referenceId\":\"" + jobId + "\"");

      status.set(403);
      assertThatThrownBy(() -> client.consumePost(userId, jobId))
          .isInstanceOf(JobException.class)
          .satisfies(
              error -> {
                JobException jobError = (JobException) error;
                assertThat(jobError.getType()).isEqualTo(JobException.FailureType.FORBIDDEN);
                assertThat(jobError.getCode()).isEqualTo("QUOTA_EXCEEDED");
              });
    } finally {
      server.stop(0);
    }
  }
}
