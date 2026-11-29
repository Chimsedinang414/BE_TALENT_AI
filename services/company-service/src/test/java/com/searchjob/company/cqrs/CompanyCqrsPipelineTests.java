package com.searchjob.company.cqrs;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.searchjob.company.adapter.out.search.*;
import com.searchjob.company.application.dto.request.*;
import com.searchjob.company.application.dto.response.*;
import com.searchjob.company.application.port.in.*;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

@EnabledIfEnvironmentVariable(named = "CQRS_TEST_ENABLED", matches = "true")
@SpringBootTest(
    properties = {
      "company.cqrs.read-store=elasticsearch",
      "company.cqrs.consumer-enabled=true",
      "spring.sql.init.mode=never",
      "spring.jpa.hibernate.ddl-auto=update",
      "spring.cache.type=none",
      "spring.jpa.properties.hibernate.generate_statistics=true"
    })
@AutoConfigureMockMvc
class CompanyCqrsPipelineTests {
  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry r) {
    r.add("spring.kafka.bootstrap-servers", () -> env("KAFKA_BROKERS"));
    r.add("spring.datasource.url", () -> env("CQRS_TEST_DB_URL"));
    r.add("spring.datasource.username", () -> "postgres");
    r.add("spring.datasource.password", () -> "cqrs_qa_only");
    r.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
    r.add("company.cqrs.elasticsearch-url", () -> env("CQRS_TEST_ELASTICSEARCH_URL"));
    r.add("company.cqrs.index", () -> "company_qa_projection_v1");
  }

  @Autowired CompanyCommandUseCase commands;
  @Autowired CompanyQueryUseCase queries;
  @Autowired ProjectionClient elastic;
  @Autowired JdbcTemplate jdbc;
  @Autowired ObjectMapper mapper;
  @Autowired MockMvc mvc;
  @Autowired KafkaListenerEndpointRegistry listeners;
  @Autowired jakarta.persistence.EntityManagerFactory emf;

  @BeforeAll
  static void configure(@Autowired ObjectMapper mapper) throws Exception {
    register("company", mapper);
  }

  static CompanyUpsertRequest request(
      String name, String description, Long industry, Integer size) {
    return new CompanyUpsertRequest(
        name,
        description,
        UUID.randomUUID().toString(),
        null,
        size,
        null,
        null,
        null,
        null,
        null,
        industry);
  }

  CompanyResponse create() throws Exception {
    var d =
        commands.upsert(
            UUID.randomUUID(), request("CQRS-" + UUID.randomUUID(), "Original", null, 20));
    await(() -> queries.getPublic(d.id()).version().equals(d.version()));
    return d;
  }

  @Test
  void committedCommandsReachRestAndReadsDoNotLoadPostgres() throws Exception {
    var d = create();
    mvc.perform(get("/api/v1/companies/" + d.id()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.name").value(d.name()));
    var stats = emf.unwrap(org.hibernate.SessionFactory.class).getStatistics();
    var listener = listeners.getListenerContainer("companyProjection");
    listener.stop();
    try {
      stats.clear();
      queries.getPublic(d.id());
      var q = new CompanySearchRequest();
      q.setName(d.name());
      assertEquals(1, queries.searchCompanies(q).totalElements());
      assertEquals(0, stats.getPrepareStatementCount());
    } finally {
      listener.start();
    }
  }

  @Test
  void lagDoesNotChangeCommandResponseAndCatchesUpOnResume() throws Exception {
    var listener = listeners.getListenerContainer("companyProjection");
    listener.stop();
    UUID owner = UUID.randomUUID();
    CompanyResponse d;
    try {
      d =
          commands.upsert(
              owner, request("Lag-" + UUID.randomUUID(), "Committed while paused", null, 10));
      assertEquals(
          d.name(),
          jdbc.queryForObject(
              "SELECT company_name FROM company.companies WHERE id=?", String.class, d.id()));
      assertThrows(
          com.searchjob.company.domain.exception.CompanyException.class,
          () -> queries.getPublic(d.id()));
    } finally {
      listener.start();
    }
    await(() -> queries.getOwn(owner).id().equals(d.id()));
  }

  @Test
  void companySizeAndLiteralSearchFiltersUseTheProjection() throws Exception {
    var name = "ĐẠI HỌC Literal*?" + UUID.randomUUID();
    var d = commands.upsert(UUID.randomUUID(), request(name, "Filter", null, 75));
    await(() -> queries.getPublic(d.id()).id().equals(d.id()));
    var q = new CompanySearchRequest();
    q.setName(name.toLowerCase(Locale.ROOT));
    q.setMinSize(70);
    q.setMaxSize(80);
    await(() -> queries.searchCompanies(q).totalElements() == 1);
    q.setMinSize(76);
    assertEquals(0, queries.searchCompanies(q).totalElements());
  }

  @Test
  void referenceChangesAndCompanyCountsAreReprojected() throws Exception {
    Long industry =
        jdbc.queryForObject(
            "INSERT INTO company.industries(industry_name) VALUES (?) RETURNING industry_id",
            Long.class,
            "Industry-" + UUID.randomUUID());
    var a =
        commands.upsert(
            UUID.randomUUID(), request("First-" + UUID.randomUUID(), "A", industry, 10));
    var b =
        commands.upsert(
            UUID.randomUUID(), request("Second-" + UUID.randomUUID(), "B", industry, 10));
    await(
        () ->
            queries.getPublic(a.id()).industry().companyCount() == 2
                && queries.getPublic(b.id()).industry().companyCount() == 2);
    var updatedName = "Updated industry-" + UUID.randomUUID();
    jdbc.update(
        "UPDATE company.industries SET industry_name=? WHERE industry_id=?",
        updatedName,
        industry);
    await(
        () ->
            queries.getPublic(a.id()).industry().name().equals(updatedName)
                && queries.getPublic(b.id()).industry().name().equals(updatedName));
  }

  @Test
  void physicalDeletesLeaveDurableTombstonesAndRejectOldReplay() throws Exception {
    var d = create();
    var old =
        elastic.successful("GET", "/" + elastic.index() + "/_doc/" + d.id(), null).path("_source");
    jdbc.update("DELETE FROM company.companies WHERE id=?", d.id());
    await(
        () ->
            elastic
                .successful("GET", "/" + elastic.index() + "/_doc/" + d.id(), null)
                .path("_source")
                .path("deleted")
                .asBoolean());
    elastic.index(d.id(), old.path("cdcLsn").asLong(), mapper.convertValue(old, Map.class));
    assertThrows(
        com.searchjob.company.domain.exception.CompanyException.class,
        () -> queries.getPublic(d.id()));
  }

  @Test
  void elasticsearchWriteOutageDoesNotRollBackCommandsAndConsumerRetries() throws Exception {
    var d = create();
    elastic.successful(
        "PUT", "/" + elastic.index() + "/_settings", Map.of("index.blocks.write", true));
    String description = "Changed during index outage";
    try {
      var owner =
          jdbc.queryForObject(
              "SELECT user_id FROM company.companies WHERE id=?", UUID.class, d.id());
      var result =
          commands.upsert(
              owner,
              new CompanyUpsertRequest(
                  d.name(),
                  description,
                  d.taxCode(),
                  null,
                  20,
                  null,
                  null,
                  null,
                  null,
                  null,
                  null));
      assertEquals(description, result.description());
      Thread.sleep(1000);
      assertEquals(
          description,
          jdbc.queryForObject(
              "SELECT description FROM company.companies WHERE id=?", String.class, d.id()));
    } finally {
      elastic.successful(
          "PUT", "/" + elastic.index() + "/_settings", Map.of("index.blocks.write", false));
    }
    await(() -> queries.getPublic(d.id()).description().equals(description));
  }

  static final HttpClient HTTP = HttpClient.newHttpClient();

  static String env(String name) {
    var value = System.getenv(name);
    if (value == null || value.isBlank())
      throw new IllegalStateException("Set " + name + " using the isolated recruitment QA runner");
    return value;
  }

  static void await(java.util.function.BooleanSupplier condition) throws Exception {
    long deadline = System.nanoTime() + java.time.Duration.ofSeconds(60).toNanos();
    Throwable last = null;
    while (System.nanoTime() < deadline) {
      try {
        if (condition.getAsBoolean()) return;
      } catch (RuntimeException | AssertionError e) {
        last = e;
      }
      Thread.sleep(150);
    }
    throw new AssertionError("Projection did not catch up within 60 seconds", last);
  }

  static void register(String service, ObjectMapper mapper) throws Exception {
    var path = Path.of("../../infrastructure/debezium/" + service + "-connector.json");
    var request =
        HttpRequest.newBuilder(
                URI.create(
                    env("CQRS_TEST_CONNECT_URL")
                        + "/connectors/"
                        + service
                        + "-postgres-cdc/config"))
            .header("Content-Type", "application/json")
            .PUT(HttpRequest.BodyPublishers.ofString(Files.readString(path)))
            .build();
    var response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
    assertTrue(response.statusCode() == 200 || response.statusCode() == 201, response.body());
    await(
        () -> {
          try {
            var r =
                HTTP.send(
                    HttpRequest.newBuilder(
                            URI.create(
                                env("CQRS_TEST_CONNECT_URL")
                                    + "/connectors/"
                                    + service
                                    + "-postgres-cdc/status"))
                        .build(),
                    HttpResponse.BodyHandlers.ofString());
            var state = mapper.readTree(r.body());
            return "RUNNING".equals(state.path("connector").path("state").asText())
                && !state.path("tasks").isEmpty()
                && "RUNNING".equals(state.path("tasks").get(0).path("state").asText());
          } catch (Exception e) {
            return false;
          }
        });
  }
}
