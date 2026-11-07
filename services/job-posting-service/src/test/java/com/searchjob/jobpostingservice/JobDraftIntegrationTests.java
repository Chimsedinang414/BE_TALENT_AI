package com.searchjob.jobpostingservice;

import com.searchjob.jobpostingservice.client.CompanyClient;
import com.searchjob.jobpostingservice.dto.request.JobPostCreationRequest;
import com.searchjob.jobpostingservice.service.JobPostService;
import com.searchjob.jobpostingservice.entity.*;
import com.searchjob.jobpostingservice.repository.*;
import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "jobs.grpc.enabled=false")
class JobDraftIntegrationTests {
    static final String SECRET = "integration-test-key-with-at-least-32-bytes!";
    static final UUID COMPANY = UUID.fromString("90000000-0000-0000-0000-000000000001");
    static final UUID USER = UUID.fromString("90000000-0000-0000-0000-000000000002");
    static final HttpServer companyServer;
    static volatile int companyStatus = 200;
    static {
        try {
            companyServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            companyServer.createContext("/api/v1/recruiter/company", exchange -> {
                String body = "{\"code\":200,\"data\":{\"id\":\"" + COMPANY + "\",\"name\":\"Example\",\"verificationStatus\":\"UNVERIFIED\"}}";
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(companyStatus, bytes.length);
                try (var output = exchange.getResponseBody()) { output.write(bytes); }
            });
            companyServer.start();
        } catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }
    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("jobs.salary.usd-to-vnd-rate", () -> "25000");
        registry.add("jwt.secret", () -> SECRET);
        registry.add("clients.company.base-url", () -> "http://127.0.0.1:" + companyServer.getAddress().getPort());
    }
    @Value("${local.server.port}") int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired JobPostService service;
    @Autowired PlatformTransactionManager transactions;
    @Autowired JobPostRepository jobs;
    @Autowired SkillRepository skills;
    @Autowired SavedJobRepository savedJobs;

    @BeforeEach void reset() { companyStatus = 200; }
    @AfterAll static void stop() { companyServer.stop(0); }

    String token(String role, List<String> permissions, Instant expiry) {
        return Jwts.builder().subject(USER.toString()).claim("roles", List.of(role))
                .claim("permissions", permissions).expiration(Date.from(expiry))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
    }
    String recruiter() { return token("RECRUITER", List.of("job_post:create"), Instant.now().plusSeconds(300)); }
    HttpResponse<String> post(String body, String token) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/recruiter/jobs"))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        if (token != null) builder.header("Authorization", "Bearer " + token);
        return HttpClient.newHttpClient().send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }
    @Test void createsIncompleteDraftAndUsesResolvedCompany() throws Exception {
        var response = post("{\"title\":\"Integration draft\"}", recruiter());
        assertEquals(201, response.statusCode(), response.body());
        assertTrue(response.body().contains("\"status\":\"DRAFT\""));
        assertTrue(response.body().contains(COMPANY.toString()));
        assertTrue(jdbc.queryForObject("SELECT count(*) FROM jobs.job_posts WHERE company_id=? AND created_by=?", Long.class, COMPANY, USER) > 0);
    }
    @Test void savesSkillsAndNegotiableSalary() throws Exception {
        Long skill = jdbc.queryForObject("SELECT min(skill_id) FROM jobs.skills", Long.class);
        var response = post("{\"title\":\"With skill\",\"skillIds\":[" + skill + "],\"isSalaryNegotiable\":true}", recruiter());
        assertEquals(201, response.statusCode(), response.body());
        assertTrue(jdbc.queryForObject("SELECT count(*) FROM jobs.job_requirement_skills", Long.class) > 0);
    }
    @Test void requiresAuthenticationAndPermissions() throws Exception {
        assertEquals(401, post("{}", null).statusCode());
        assertEquals(403, post("{}", token("CANDIDATE", List.of("job_post:create"), Instant.now().plusSeconds(300))).statusCode());
        assertEquals(403, post("{}", token("RECRUITER", List.of(), Instant.now().plusSeconds(300))).statusCode());
        assertEquals(401, post("{}", token("RECRUITER", List.of("job_post:create"), Instant.now().minusSeconds(60))).statusCode());
        assertEquals(401, post("{}", "invalid-token").statusCode());
    }
    @Test void validatesRangesDuplicatesAndReferences() throws Exception {
        for (String body : List.of("{\"salaryMin\":20,\"salaryMax\":10}", "{\"salaryMin\":-1}",
                "{\"skillIds\":[1,1]}", "{\"categoryId\":999999}", "{\"skillIds\":[999999]}",
                "{\"headCount\":0}", "{\"deadline\":\"2000-01-01T00:00:00Z\"}", "{\"skillIds\":null}")) {
            var response = post(body, recruiter());
            assertEquals(400, response.statusCode(), body + response.body());
        }
    }
    @Test void ignoresClientOwnershipStatusAndAuditFields() throws Exception {
        var response = post("{\"companyId\":\"10000000-0000-0000-0000-000000000000\",\"status\":\"ACTIVE\",\"viewCount\":999}", recruiter());
        assertEquals(201, response.statusCode(), response.body());
        assertTrue(response.body().contains(COMPANY.toString()));
        assertTrue(response.body().contains("\"status\":\"DRAFT\""));
    }
    @Test void handlesMissingCompanyAndDependencyFailure() throws Exception {
        companyStatus = 404;
        assertEquals(404, post("{}", recruiter()).statusCode());
        companyStatus = 503;
        assertEquals(503, post("{}", recruiter()).statusCode());
    }
    @Test void rollsBackJobAndSkillsTogether() {
        Long skill = jdbc.queryForObject("SELECT min(skill_id) FROM jobs.skills", Long.class);
        long before = jdbc.queryForObject("SELECT count(*) FROM jobs.job_posts", Long.class);
        long skillsBefore = jdbc.queryForObject("SELECT count(*) FROM jobs.job_requirement_skills", Long.class);
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            var request = new JobPostCreationRequest();
            request.setSkillIds(List.of(skill));
            service.createDraft(USER, new CompanyClient.Company(COMPANY, "UNVERIFIED"), request);
            status.setRollbackOnly();
        });
        assertEquals(before, jdbc.queryForObject("SELECT count(*) FROM jobs.job_posts", Long.class));
        assertEquals(skillsBefore, jdbc.queryForObject("SELECT count(*) FROM jobs.job_requirement_skills", Long.class));
    }
    @Test void preservesExistingOutboxAndRunsBothMigrations() {
        assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM jobs.flyway_schema_history WHERE version IN ('1','2','3') AND success", Integer.class));
        assertNotNull(jdbc.queryForObject("SELECT to_regclass('jobs.outbox')::text", String.class));
    }
    @Test void removesOldSkillsWithoutDeletingReferenceData() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            var request = new JobPostCreationRequest();
            Long skillId = skills.findAll().getFirst().getSkillId();
            request.setSkillIds(List.of(skillId));
            var created = service.createDraft(USER, new CompanyClient.Company(COMPANY, "VERIFIED"), request);
            var job = jobs.findById(created.jobPostId()).orElseThrow();
            job.getSkills().clear();
            jobs.flush();
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM jobs.job_requirement_skills WHERE job_post_id=?", Integer.class, created.jobPostId()));
            assertTrue(skills.existsById(skillId));
            status.setRollbackOnly();
        });
    }
    @Test void rejectsDuplicateSavedJobsAndKeepsOneRecord() {
        var created = service.createDraft(USER, new CompanyClient.Company(COMPANY, "VERIFIED"), new JobPostCreationRequest());
        var job = jobs.findById(created.jobPostId()).orElseThrow();
        SavedJob first = new SavedJob();
        first.setUserId(USER);
        first.setJobPost(job);
        savedJobs.saveAndFlush(first);
        SavedJob duplicate = new SavedJob();
        duplicate.setUserId(USER);
        duplicate.setJobPost(job);
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () -> savedJobs.saveAndFlush(duplicate));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM jobs.saved_jobs WHERE user_id=? AND job_post_id=?", Integer.class, USER, created.jobPostId()));
    }
    @Test void salaryRequestSettersNormalizeCreateAndUpdateWithoutChangingOtherFields() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            var company = new CompanyClient.Company(COMPANY, "VERIFIED");
            var request = new JobPostCreationRequest();
            request.setTitle("Salary setters");
            request.setSalaryCurrency("USD");
            request.setSalaryMin(1000L);
            request.setSalaryMax(2000L);
            var created = service.createDraft(USER, company, request);
            assertEquals(25000000L, created.salaryMinVnd());
            assertEquals(50000000L, created.salaryMaxVnd());
            var update = new com.searchjob.jobpostingservice.dto.request.JobPostUpdateRequest();
            update.setVersion(created.version());
            update.setTitle("Updated through setters");
            update.setSalaryCurrency("VND");
            update.setSalaryMin(30000000L);
            update.setSalaryMax(40000000L);
            var updated = service.update(created.jobPostId(), company, update);
            assertEquals(30000000L, updated.salaryMinVnd());
            assertEquals(40000000L, updated.salaryMaxVnd());
            var entity = jobs.findById(created.jobPostId()).orElseThrow();
            entity.setTitle("Entity setter unrelated to salary");
            jobs.flush();
            var reloaded = service.getOwn(created.jobPostId(), COMPANY);
            assertEquals("Entity setter unrelated to salary", reloaded.title());
            assertEquals(30000000L, reloaded.salaryMinVnd());
            assertEquals(40000000L, reloaded.salaryMaxVnd());
            status.setRollbackOnly();
        });
    }

    @Test void rejectsStaleJobUpdate() {
        var created = service.createDraft(USER, new CompanyClient.Company(COMPANY, "VERIFIED"), new JobPostCreationRequest());
        var first = jobs.findById(created.jobPostId()).orElseThrow();
        var stale = jobs.findById(created.jobPostId()).orElseThrow();
        first.setTitle("First writer");
        jobs.saveAndFlush(first);
        stale.setTitle("Stale writer");
        assertThrows(org.springframework.orm.ObjectOptimisticLockingFailureException.class, () -> jobs.saveAndFlush(stale));
    }
}
