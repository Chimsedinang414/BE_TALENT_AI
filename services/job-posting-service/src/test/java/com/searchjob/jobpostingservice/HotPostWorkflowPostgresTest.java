package com.searchjob.jobpostingservice;

import static org.assertj.core.api.Assertions.*;

import com.searchjob.jobpostingservice.application.command.JobSearchRequest;
import com.searchjob.jobpostingservice.application.port.CompanyPort;
import com.searchjob.jobpostingservice.application.usecase.HotPostUseCase;
import com.searchjob.jobpostingservice.application.usecase.JobReadUseCase;
import com.searchjob.jobpostingservice.infrastructure.messaging.HotPostDecisionConsumer;
import com.searchjob.jobpostingservice.infrastructure.messaging.HotPostWorkflowJdbcAdapter;
import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.ObjectMapper;

@EnabledIfSystemProperty(named = "hot.tests.postgres", matches = "true")
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "jobs.grpc.enabled=false", "jobs.cqrs.read-store=postgres",
          "jobs.cqrs.consumer-enabled=false",
      "jobs.scheduling-enabled=false", "spring.kafka.listener.auto-startup=false",
          "spring.cache.type=none"
    })
class HotPostWorkflowPostgresTest {
  static final UUID USER = UUID.randomUUID(), COMPANY = UUID.randomUUID();
  static final String SECRET = "hot-jobs-integration-local-signing-key-32-bytes";
  static final MutableClock CLOCK = new MutableClock();
  static final HttpServer companyServer;

  static {
    try {
      companyServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
      companyServer.createContext(
          "/api/v1/recruiter/company",
          e -> {
            var bytes =
                ("{\"data\":{\"id\":\""
                        + COMPANY
                        + "\",\"verificationStatus\":\"VERIFIED\",\"status\":\"ACTIVE\"}}")
                    .getBytes(StandardCharsets.UTF_8);
            e.getResponseHeaders().set("Content-Type", "application/json");
            e.sendResponseHeaders(200, bytes.length);
            try (var out = e.getResponseBody()) {
              out.write(bytes);
            }
          });
      companyServer.start();
    } catch (Exception ex) {
      throw new ExceptionInInitializerError(ex);
    }
  }

  @DynamicPropertySource
  static void config(DynamicPropertyRegistry p) {
    p.add("jwt.secret", () -> SECRET);
    p.add(
        "clients.company.base-url",
        () -> "http://127.0.0.1:" + companyServer.getAddress().getPort());
  }

  @TestConfiguration
  static class TimeConfig {
    @Bean
    @Primary
    Clock hotJobTestClock() {
      return CLOCK;
    }
  }

  @Autowired JdbcTemplate jdbc;
  @Autowired HotPostUseCase service;
  @Autowired HotPostWorkflowJdbcAdapter workflow;
  @Autowired HotPostDecisionConsumer consumer;
  @Autowired JobReadUseCase read;
  @Autowired ObjectMapper mapper;

  @Value("${local.server.port}")
  int port;

  UUID job;

  @BeforeEach
  void setup() {
    // PostgreSQL timestamps retain microseconds; use the same precision for expiry assertions.
    CLOCK.now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    job = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO"
            + " jobs.job_posts(job_post_id,company_id,created_by,title,category_id,deadline,post_status,published_at)"
            + " VALUES (?,?,?,'Hot test', (SELECT min(category_id) FROM"
            + " jobs.job_categories),?,'ACTIVE',?)",
        job,
        COMPANY,
        USER,
        Timestamp.from(CLOCK.now.plusSeconds(86400 * 60L)),
        Timestamp.from(CLOCK.now));
  }

  @AfterAll
  static void stop() {
    companyServer.stop(0);
  }

  CompanyPort.Company company() {
    return new CompanyPort.Company(COMPANY, "VERIFIED", "ACTIVE", "Test");
  }

  HotPostWorkflowJdbcAdapter.Decision granted(UUID request, UUID grant, Instant until) {
    return new HotPostWorkflowJdbcAdapter.Decision(
        request, COMPANY, job, grant, UUID.randomUUID(), until, null);
  }

  UUID request() {
    return service.request(USER, company(), job, UUID.randomUUID()).requestId();
  }

  int outbox(String type) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM jobs.hot_outbox WHERE event_type=? AND"
            + " payload->'payload'->>'requestId' IN (SELECT request_id::text FROM jobs.hot_requests"
            + " WHERE job_id=?)",
        Integer.class,
        type,
        job);
  }

  @Test
  void repeatAndDoubleClickProduceOneDurableRequest() {
    UUID key = UUID.randomUUID();
    var first = service.request(USER, company(), job, key);
    assertThat(service.request(USER, company(), job, key).requestId()).isEqualTo(first.requestId());
    assertThat(service.request(USER, company(), job, UUID.randomUUID()).requestId())
        .isEqualTo(first.requestId());
    assertThat(outbox("hot_post.requested")).isEqualTo(1);
  }

  @Test
  void grantMarksDatabaseAndSearchAndExpiresAtReadTime() throws Exception {
    UUID request = request();
    UUID grant = UUID.randomUUID();
    Instant until = CLOCK.now.plusSeconds(60);
    workflow.apply("hot_post.granted", granted(request, grant, until));
    assertThat(
            jdbc.queryForObject(
                "SELECT is_hot FROM jobs.job_posts WHERE job_post_id=?", Boolean.class, job))
        .isTrue();
    assertThat(read.getPublic(job).isHot()).isTrue();
    assertThat(read.getOwn(job, COMPANY).isHot()).isTrue();
    var publicResponse =
        HttpClient.newHttpClient()
            .send(
                HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + port + "/api/v1/jobs/" + job))
                    .GET()
                    .build(),
                HttpResponse.BodyHandlers.ofString());
    assertThat(publicResponse.statusCode()).isEqualTo(200);
    assertThat(mapper.readTree(publicResponse.body()).path("data").path("isHot").asBoolean())
        .isTrue();
    var filter = new JobSearchRequest();
    filter.setCompanyId(COMPANY);
    filter.setHotOnly(true);
    assertThat(read.search(filter).items()).anyMatch(j -> job.equals(j.jobPostId()) && j.isHot());
    workflow.apply("hot_post.granted", granted(request, grant, until));
    assertThat(
            jdbc.queryForObject(
                "SELECT version FROM jobs.job_posts WHERE job_post_id=?", Long.class, job))
        .isEqualTo(1L);
    CLOCK.now = until.plusSeconds(1);
    assertThat(read.getPublic(job).isHot()).isFalse();
    assertThat(read.search(filter).items()).noneMatch(j -> job.equals(j.jobPostId()));
  }

  @Test
  void rejectedRequestLeavesJobOrdinary() {
    UUID request = request();
    workflow.apply(
        "hot_post.rejected",
        new HotPostWorkflowJdbcAdapter.Decision(
            request, COMPANY, job, null, null, null, "HOT_POST_QUOTA_EXCEEDED"));
    assertThat(service.status(company(), job).status()).isEqualTo("REJECTED");
    assertThat(service.status(company(), job).errorCode()).isEqualTo("HOT_POST_QUOTA_EXCEEDED");
    assertThat(read.getPublic(job).isHot()).isFalse();
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(strings = {"HIDDEN", "PAUSED"})
  void temporaryInvisibilityRetainsHotGrantWithoutAnotherRequest(String status) {
    UUID request = request(), grant = UUID.randomUUID();
    Instant until = CLOCK.now.plusSeconds(3600);
    workflow.apply("hot_post.granted", granted(request, grant, until));
    jdbc.update("UPDATE jobs.job_posts SET post_status=? WHERE job_post_id=?", status, job);

    workflow.expireHotFlags();
    assertThat(read.getOwn(job, COMPANY).isHot()).isFalse();
    assertThat(jdbc.queryForObject(
        "SELECT is_hot FROM jobs.job_posts WHERE job_post_id=?", Boolean.class, job)).isTrue();

    // Admin unhide moves to PAUSED before the recruiter resumes the job.
    jdbc.update("UPDATE jobs.job_posts SET post_status='PAUSED' WHERE job_post_id=?", job);
    workflow.expireHotFlags();
    jdbc.update("UPDATE jobs.job_posts SET post_status='ACTIVE' WHERE job_post_id=?", job);
    assertThat(read.getPublic(job).isHot()).isTrue();
    assertThat(read.getOwn(job, COMPANY).hotUntil()).isEqualTo(until);
    assertThat(service.status(company(), job).grantId()).isEqualTo(grant);
    assertThat(service.request(USER, company(), job, UUID.randomUUID()).requestId())
        .isEqualTo(request);
    assertThat(outbox("hot_post.requested")).isEqualTo(1);
  }

  @Test
  void resumingAfterHotExpiryDoesNotRestoreHotDisplay() {
    UUID request = request();
    Instant until = CLOCK.now.plusSeconds(60);
    workflow.apply("hot_post.granted", granted(request, UUID.randomUUID(), until));
    jdbc.update("UPDATE jobs.job_posts SET post_status='HIDDEN' WHERE job_post_id=?", job);
    workflow.expireHotFlags();
    CLOCK.now = until.plusSeconds(1);
    jdbc.update("UPDATE jobs.job_posts SET post_status='ACTIVE' WHERE job_post_id=?", job);
    assertThat(read.getPublic(job).isHot()).isFalse();
    assertThat(read.getOwn(job, COMPANY).hotUntil()).isEqualTo(until);
    assertThat(outbox("hot_post.requested")).isEqualTo(1);
  }

  @Test
  void resumingAfterRevocationDoesNotRestoreHotDisplay() {
    UUID request = request(), grant = UUID.randomUUID();
    var decision = granted(request, grant, CLOCK.now.plusSeconds(3600));
    workflow.apply("hot_post.granted", decision);
    jdbc.update("UPDATE jobs.job_posts SET post_status='HIDDEN' WHERE job_post_id=?", job);
    workflow.expireHotFlags();
    workflow.apply("hot_post.revoked", decision);
    jdbc.update("UPDATE jobs.job_posts SET post_status='ACTIVE' WHERE job_post_id=?", job);
    assertThat(read.getPublic(job).isHot()).isFalse();
    assertThat(service.status(company(), job).errorCode()).isEqualTo("HOT_GRANT_REVOKED");
    assertThat(outbox("hot_post.requested")).isEqualTo(1);
  }

  @Test
  void closeWhileGrantIsInFlightQueuesOneCompensation() {
    UUID request = request(), grant = UUID.randomUUID();
    jdbc.update("UPDATE jobs.job_posts SET post_status='CLOSED' WHERE job_post_id=?", job);
    workflow.apply("hot_post.granted", granted(request, grant, CLOCK.now.plusSeconds(60)));
    workflow.apply("hot_post.granted", granted(request, grant, CLOCK.now.plusSeconds(60)));
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM jobs.hot_outbox WHERE event_type='hot_post.release_requested'"
                    + " AND payload->'payload'->>'grantId'=?",
                Integer.class,
                grant.toString()))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT is_hot FROM jobs.job_posts WHERE job_post_id=?", Boolean.class, job))
        .isFalse();
  }

  @Test
  void revocationBeforeDelayedGrantCannotResurrectHotStatus() {
    UUID request = request(), grant = UUID.randomUUID();
    workflow.apply("hot_post.revoked", granted(request, grant, CLOCK.now.plusSeconds(60)));
    workflow.apply("hot_post.granted", granted(request, grant, CLOCK.now.plusSeconds(60)));
    assertThat(
            jdbc.queryForObject(
                "SELECT is_hot FROM jobs.job_posts WHERE job_post_id=?", Boolean.class, job))
        .isFalse();
    assertThat(service.status(company(), job).status()).isEqualTo("REJECTED");
  }

  @Test
  void serializedSubscriptionDecisionIsAcceptedAndRevoked() {
    UUID request = request(), grant = UUID.randomUUID(), subscription = UUID.randomUUID();
    consumer.onDecision(
        mapper.writeValueAsString(
            Map.of(
                "eventType",
                "hot_post.granted",
                "payload",
                Map.of(
                    "requestId",
                    request,
                    "companyId",
                    COMPANY,
                    "jobId",
                    job,
                    "grantId",
                    grant,
                    "subscriptionId",
                    subscription,
                    "periodId",
                    UUID.randomUUID(),
                    "hotUntil",
                    CLOCK.now.plusSeconds(60)))));
    assertThat(read.getPublic(job).isHot()).isTrue();
    consumer.onDecision(
        mapper.writeValueAsString(
            Map.of(
                "eventType",
                "hot_post.revoked",
                "payload",
                Map.of("companyId", COMPANY, "jobId", job, "grantId", grant))));
    assertThat(read.getPublic(job).isHot()).isFalse();
    assertThat(service.status(company(), job).errorCode()).isEqualTo("HOT_GRANT_REVOKED");
  }

  @Test
  void expiredGrantRejectionCompensatesOnlyIfItWasNeverApplied() {
    UUID request = request(), grant = UUID.randomUUID();
    workflow.apply(
        "hot_post.rejected",
        new HotPostWorkflowJdbcAdapter.Decision(
            request, COMPANY, job, grant, null, null, "HOT_GRANT_REVOKED"));
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM jobs.hot_outbox WHERE event_type='hot_post.release_requested'"
                    + " AND payload->'payload'->>'grantId'=?",
                Integer.class,
                grant.toString()))
        .isEqualTo(1);
  }

  @Test
  void restRequiresRecruiterPermissionAndUuidIdempotencyKey() throws Exception {
    assertThat(http("POST", null, null).statusCode()).isEqualTo(401);
    assertThat(http("POST", "CANDIDATE", UUID.randomUUID().toString()).statusCode()).isEqualTo(403);
    assertThat(http("POST", "RECRUITER", null).statusCode()).isEqualTo(400);
    assertThat(http("POST", "RECRUITER", "bad-key").statusCode()).isEqualTo(400);
    var response = http("POST", "RECRUITER", UUID.randomUUID().toString());
    assertThat(response.statusCode()).isEqualTo(202);
    assertThat(mapper.readTree(response.body()).path("status").asText()).isEqualTo("PENDING");
    assertThat(http("GET", "RECRUITER", null).statusCode()).isEqualTo(200);
  }

  HttpResponse<String> http(String method, String role, String key) throws Exception {
    var b =
        HttpRequest.newBuilder(
            URI.create("http://127.0.0.1:" + port + "/api/v1/recruiter/jobs/" + job + "/hot"));
    if (role != null) {
      String token =
          Jwts.builder()
              .subject(USER.toString())
              .claim("roles", List.of(role))
              .claim("permissions", List.of("job_post:*"))
              .expiration(Date.from(Instant.now().plusSeconds(3600)))
              .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
              .compact();
      b.header("Authorization", "Bearer " + token);
    }
    if (key != null) b.header("Idempotency-Key", key);
    return HttpClient.newHttpClient()
        .send(
            b.method(method, HttpRequest.BodyPublishers.noBody()).build(),
            HttpResponse.BodyHandlers.ofString());
  }

  static class MutableClock extends Clock {
    volatile Instant now = Instant.now();

    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    public Clock withZone(ZoneId zone) {
      return this;
    }

    public Instant instant() {
      return now;
    }
  }
}
