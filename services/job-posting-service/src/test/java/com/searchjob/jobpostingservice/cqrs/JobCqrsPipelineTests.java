package com.searchjob.jobpostingservice.cqrs;

import static org.junit.jupiter.api.Assertions.*;

import com.searchjob.jobpostingservice.application.command.*;
import com.searchjob.jobpostingservice.application.port.CompanyPort;
import com.searchjob.jobpostingservice.application.result.*;
import com.searchjob.jobpostingservice.application.usecase.*;
import com.searchjob.jobpostingservice.domain.model.*;
import com.searchjob.jobpostingservice.infrastructure.search.*;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.test.context.*;
import tools.jackson.databind.ObjectMapper;

@EnabledIfEnvironmentVariable(named = "CQRS_TEST_ENABLED", matches = "true")
@SpringBootTest(
    properties = {
      "jobs.cqrs.read-store=elasticsearch",
      "jobs.cqrs.consumer-enabled=true",
      "jobs.grpc.enabled=false",
      "jobs.scheduling-enabled=false",
      "spring.cache.type=none",
      "spring.jpa.properties.hibernate.generate_statistics=true"
    })
class JobCqrsPipelineTests {
  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry r) {
    r.add("jobs.cqrs.elasticsearch-url", () -> env("CQRS_TEST_ELASTICSEARCH_URL"));
    r.add("jobs.cqrs.index", () -> "jobs_qa_projection_v1");
  }

  @Autowired JobCommandUseCase commands;
  @Autowired JobReadUseCase queries;
  @Autowired JobEligibilityUseCase eligibility;
  @Autowired ProjectionClient elastic;
  @Autowired JdbcTemplate jdbc;
  @Autowired ObjectMapper mapper;
  @Autowired KafkaListenerEndpointRegistry listeners;
  @Autowired jakarta.persistence.EntityManagerFactory emf;

  @BeforeAll
  static void configure(@Autowired ObjectMapper mapper) throws Exception {
    register("jobs", mapper);
  }

  JobPostResponse create() throws Exception {
    var company = new CompanyPort.Company(UUID.randomUUID(), "VERIFIED", "Test company");
    Long category =
        jdbc.queryForObject(
            "INSERT INTO jobs.job_categories(category_name) VALUES (?) RETURNING category_id",
            Long.class,
            "QA-" + UUID.randomUUID());
    var r = new JobPostCreationRequest();
    r.setTitle("CQRS-ĐẠI HỌC-*?" + UUID.randomUUID());
    r.setDescription("Projection description");
    r.setRequirements("Java");
    r.setCategoryId(category);
    r.setLocation("Da Nang");
    r.setIsSalaryNegotiable(true);
    r.setExperienceLevel(ExperienceLevel.JUNIOR);
    r.setJobType(JobType.FULL_TIME);
    r.setWorkMode(WorkMode.REMOTE);
    r.setHeadCount(1);
    r.setDeadline(Instant.now().plusSeconds(86400));
    var draft = commands.createDraft(UUID.randomUUID(), company, r);
    var result =
        commands.command(
            draft.jobPostId(), company, "publish", new JobCommandRequest(draft.version(), null));
    await(
        () -> queries.getOwn(result.jobPostId(), company.id()).version().equals(result.version()));
    return result;
  }

  @Test
  void publishedJobCanBeReadAndSearchedWithoutPostgresQueries() throws Exception {
    var d = create();
    await(() -> queries.getPublic(d.jobPostId()).title().equals(d.title()));
    var listener = listeners.getListenerContainer("jobsProjection");
    listener.stop();
    try {
      var stats = emf.unwrap(org.hibernate.SessionFactory.class).getStatistics();
      stats.clear();
      queries.getPublic(d.jobPostId());
      var q = new JobSearchRequest();
      q.setKeyword(d.title());
      assertEquals(1, queries.search(q).totalElements());
      assertEquals(0, stats.getPrepareStatementCount());
    } finally {
      listener.start();
    }
  }

  @Test
  void eligibilityUsesCommittedSqlWhenReadProjectionLags() throws Exception {
    var d = create();
    await(() -> queries.getPublic(d.jobPostId()).version().equals(d.version()));
    var listener = listeners.getListenerContainer("jobsProjection");
    listener.stop();
    try {
      commands.command(
          d.jobPostId(),
          new CompanyPort.Company(d.companyId(), "VERIFIED"),
          "close",
          new JobCommandRequest(d.version(), null));
      assertFalse(eligibility.status(d.jobPostId()).accepting());
      assertEquals("closed", eligibility.status(d.jobPostId()).status());
      assertEquals(d.version(), queries.getPublic(d.jobPostId()).version());
    } finally {
      listener.start();
    }
    await(() -> queries.getOwn(d.jobPostId(), d.companyId()).status() == PostStatus.CLOSED);
  }

  @Test
  void companyVisibilityChangesHideAndRestorePublicJobs() throws Exception {
    var d = create();
    await(() -> queries.getPublic(d.jobPostId()).version().equals(d.version()));
    jdbc.update(
        "UPDATE jobs.company_visibility SET eligible=false WHERE company_id=?", d.companyId());
    await(
        () -> {
          try {
            queries.getPublic(d.jobPostId());
            return false;
          } catch (com.searchjob.jobpostingservice.application.exception.JobException e) {
            return e.getCode().equals("JOB_NOT_FOUND");
          }
        });
    jdbc.update(
        "UPDATE jobs.company_visibility SET eligible=true WHERE company_id=?", d.companyId());
    await(() -> queries.getPublic(d.jobPostId()).version().equals(d.version()));
  }

  @Test
  void softDeleteAndPhysicalDeleteCannotBeResurrectedByOldReplay() throws Exception {
    var d = create();
    var old =
        elastic
            .successful("GET", "/" + elastic.index() + "/_doc/" + d.jobPostId(), null)
            .path("_source");
    commands.delete(d.jobPostId(), d.companyId(), d.version());
    await(
        () ->
            elastic
                .successful("GET", "/" + elastic.index() + "/_doc/" + d.jobPostId(), null)
                .path("_source")
                .path("deleted")
                .asBoolean());
    elastic.index(d.jobPostId(), old.path("cdcLsn").asLong(), mapper.convertValue(old, Map.class));
    assertThrows(
        com.searchjob.jobpostingservice.application.exception.JobException.class,
        () -> queries.getOwn(d.jobPostId(), d.companyId()));
    jdbc.update("DELETE FROM jobs.job_posts WHERE job_post_id=?", d.jobPostId());
    await(
        () ->
            elastic
                    .successful("GET", "/" + elastic.index() + "/_doc/" + d.jobPostId(), null)
                    .path("_source")
                    .path("cdcLsn")
                    .asLong()
                > old.path("cdcLsn").asLong());
  }

  @Test
  void salaryOverlapAndFiltersStayInElasticsearch() throws Exception {
    var d = create();
    jdbc.update(
        "UPDATE jobs.job_posts SET"
            + " is_salary_negotiable=false,salary_min=10,salary_max=20,salary_currency='USD',version=version+1"
            + " WHERE job_post_id=?",
        d.jobPostId());
    await(() -> Long.valueOf(10).equals(queries.getOwn(d.jobPostId(), d.companyId()).salaryMin()));
    var q = new JobSearchRequest();
    q.setKeyword(d.title());
    q.setSalaryCurrency("USD");
    q.setSalaryMin(15L);
    q.setSalaryMax(25L);
    await(() -> queries.search(q).totalElements() == 1);
    q.setSalaryMin(21L);
    assertEquals(0, queries.search(q).totalElements());
    q.setSalaryMin(15L);
    q.setSalaryCurrency("VND");
    assertEquals(0, queries.search(q).totalElements());
  }

  @Test
  void indexingFailureLeavesCommandCommittedAndRetriesAfterRepair() throws Exception {
    var d = create();
    elastic.successful(
        "PUT", "/" + elastic.index() + "/_settings", Map.of("index.blocks.write", true));
    try {
      var result =
          commands.command(
              d.jobPostId(),
              new CompanyPort.Company(d.companyId(), "VERIFIED"),
              "pause",
              new JobCommandRequest(d.version(), null));
      assertEquals(PostStatus.PAUSED, result.status());
      assertEquals(
          "PAUSED",
          jdbc.queryForObject(
              "SELECT post_status FROM jobs.job_posts WHERE job_post_id=?",
              String.class,
              d.jobPostId()));
      Thread.sleep(1000);
    } finally {
      elastic.successful(
          "PUT", "/" + elastic.index() + "/_settings", Map.of("index.blocks.write", false));
    }
    await(() -> queries.getOwn(d.jobPostId(), d.companyId()).status() == PostStatus.PAUSED);
  }

  static final HttpClient HTTP = HttpClient.newHttpClient();

  @Test
  void provinceAndWardFiltersMustMatchTheSameAddress() throws Exception {
    var d = create();
    var addresses =
        jdbc.query(
            """
            SELECT p.id, min(w.id) FROM jobs.locations p
            JOIN jobs.locations w ON w.parent_id=p.id AND w.type='WARD'
            WHERE p.type='PROVINCE' GROUP BY p.id ORDER BY p.id LIMIT 2
            """,
            (row, n) -> new long[] {row.getLong(1), row.getLong(2)});
    assertEquals(2, addresses.size());
    for (int i = 0; i < 2; i++) {
      var a = addresses.get(i);
      jdbc.update(
          "INSERT INTO jobs.job_post_locations(job_post_id,position,province_id,ward_id) VALUES"
              + " (?,?,?,?)",
          d.jobPostId(),
          i,
          a[0],
          a[1]);
    }
    await(() -> queries.getOwn(d.jobPostId(), d.companyId()).locations().size() == 2);
    var q = new JobSearchRequest();
    q.setKeyword(d.title().toLowerCase(Locale.ROOT));
    q.setProvinceIds(List.of(addresses.get(0)[0]));
    q.setWardIds(List.of(addresses.get(1)[1]));
    assertEquals(0, queries.search(q).totalElements());
    q.setWardIds(List.of(addresses.get(0)[1]));
    await(() -> queries.search(q).totalElements() == 1);
  }

  @Test
  void skillLinksAndSkillRenamesRefreshTheReadModel() throws Exception {
    var d = create();
    var name = "Skill-" + UUID.randomUUID();
    var skill =
        jdbc.queryForObject(
            "INSERT INTO jobs.skills(skill_name) VALUES (?) RETURNING skill_id", Long.class, name);
    jdbc.update(
        "INSERT INTO jobs.job_requirement_skills(job_post_id,skill_id) VALUES (?,?)",
        d.jobPostId(),
        skill);
    await(
        () ->
            queries.getPublic(d.jobPostId()).skills().stream()
                .anyMatch(s -> s.skillName().equals(name)));
    var renamed = "Renamed-" + UUID.randomUUID();
    jdbc.update("UPDATE jobs.skills SET skill_name=? WHERE skill_id=?", renamed, skill);
    await(
        () ->
            queries.getPublic(d.jobPostId()).skills().stream()
                .anyMatch(s -> s.skillName().equals(renamed)));
    jdbc.update(
        "DELETE FROM jobs.job_requirement_skills WHERE job_post_id=? AND skill_id=?",
        d.jobPostId(),
        skill);
    await(() -> queries.getPublic(d.jobPostId()).skills().isEmpty());
  }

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
