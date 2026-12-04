package com.searchjob.payment.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.application.port.in.*;
import com.searchjob.payment.application.port.out.*;
import com.searchjob.payment.domain.model.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@EnabledIfSystemProperty(named = "hot.tests.postgres", matches = "true")
@SpringBootTest(
    properties = {"spring.kafka.listener.auto-startup=false", "spring.kafka.enabled=false"})
@ActiveProfiles("test")
class CompanyOrderPostgresTest {
  @DynamicPropertySource
  static void db(DynamicPropertyRegistry p) {
    p.add(
        "spring.datasource.url",
        () ->
            System.getProperty(
                "hot.tests.postgres.url", "jdbc:postgresql://localhost:25439/jobs_qa"));
    p.add("spring.datasource.username", () -> "hot_test");
    p.add("spring.datasource.password", () -> "hot_test_local");
    p.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
    p.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    p.add("spring.flyway.enabled", () -> true);
  }

  @Autowired OrderUseCases orders;
  @Autowired PaymentWebhookUseCase webhooks;
  @Autowired EventPayloadSerializerPort serializer;
  @Autowired JdbcTemplate jdbc;
  @Autowired ObjectMapper mapper;
  @MockitoBean CompanyOwnershipPort ownership;
  @MockitoBean SubscriptionPlanCatalogPort catalog;
  final UUID user = UUID.randomUUID(), company = UUID.randomUUID();
  PurchasedPlan terms;

  @BeforeEach
  void setup() {
    terms =
        new PurchasedPlan(
            UUID.fromString("4a7f01c8-8924-42b7-a38f-9a489d81d290"),
            "BASIC",
            "Basic",
            new BigDecimal("499000"),
            "VND",
            30,
            Map.of("HOT_POSTS", "10", "AI_MATCHING", "true"));
    when(ownership.requireOwnedCompany(user)).thenReturn(company);
    when(catalog.planForPurchase("BASIC")).thenReturn(terms);
  }

  @Test
  void persistsVerifiedCompanyAndImmutableTermsAndEmitsThemOnPayment() throws Exception {
    var command =
        new CreateOrderCommand(
            user,
            ItemType.SUBSCRIPTION,
            "BASIC",
            null,
            "Basic",
            "VIETQR",
            "http://localhost/success",
            "http://localhost/cancel",
            UUID.randomUUID().toString());
    Order order = orders.createOrder(command);
    assertThat(order.getCompanyId()).isEqualTo(company);
    assertThat(orders.getOrderById(order.getId(), user, false).getPlanSnapshot()).isEqualTo(terms);
    Order cached = orders.createOrder(command);
    assertThat(cached.getId()).isEqualTo(order.getId());
    assertThat(cached.getCompanyId()).isEqualTo(company);
    var restored =
        serializer.deserializeOrderSnapshot(serializer.serializeOrderSnapshot(order)).orElseThrow();
    assertThat(restored.getCompanyId()).isEqualTo(company);
    assertThat(restored.getPlanSnapshot()).isEqualTo(terms);
    webhooks.processTrustedNotification(
        "VIETQR",
        new PaymentWebhookNotification(
            order.getOrderCode(),
            new BigDecimal("499000"),
            "bank-" + order.getId(),
            null,
            true,
            Instant.now()),
        "test");
    String json =
        jdbc.queryForObject(
            "SELECT payload::text FROM payment.outbox WHERE aggregate_id=? AND"
                + " event_type='payment.completed'",
            String.class,
            order.getId().toString());
    var event = mapper.readTree(json);
    assertThat(event.path("companyId").asText()).isEqualTo(company.toString());
    assertThat(event.path("planSnapshot").path("features").path("HOT_POSTS").asText())
        .isEqualTo("10");
  }

  @Test
  void tamperedAmountIsRejectedBeforeCreatingPendingOrder() {
    int before = jdbc.queryForObject("SELECT count(*) FROM payment.orders", Integer.class);
    assertThatThrownBy(
            () ->
                orders.createOrder(
                    new CreateOrderCommand(
                        user,
                        ItemType.SUBSCRIPTION,
                        "BASIC",
                        BigDecimal.ONE,
                        "Basic",
                        "VIETQR",
                        "http://localhost/success",
                        "http://localhost/cancel",
                        null)))
        .isInstanceOf(com.searchjob.payment.domain.exception.PaymentException.class);
    assertThat(jdbc.queryForObject("SELECT count(*) FROM payment.orders", Integer.class))
        .isEqualTo(before);
  }

  @Test
  void concurrentCheckoutRetriesCreateOnlyOneCompanyOrder() throws Exception {
    var command =
        new CreateOrderCommand(
            user,
            ItemType.SUBSCRIPTION,
            "BASIC",
            null,
            "Basic",
            "VIETQR",
            "http://localhost/success",
            "http://localhost/cancel",
            UUID.randomUUID().toString());
    var start = new java.util.concurrent.CountDownLatch(1);
    try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
      var attempts = new java.util.ArrayList<java.util.concurrent.Future<?>>();
      for (int i = 0; i < 2; i++)
        attempts.add(
            pool.submit(
                () -> {
                  try {
                    start.await();
                    orders.createOrder(command);
                  } catch (
                      com.searchjob.payment.domain.exception.ConcurrentRequestException expected) {
                  } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(ex);
                  }
                }));
      start.countDown();
      for (var attempt : attempts) attempt.get(10, java.util.concurrent.TimeUnit.SECONDS);
    }
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM payment.orders WHERE user_id=?", Integer.class, user))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT char_length(request_hash) FROM payment.idempotency_keys WHERE key=?",
                Integer.class,
                command.idempotencyKey()))
        .isEqualTo(64);
  }
}
