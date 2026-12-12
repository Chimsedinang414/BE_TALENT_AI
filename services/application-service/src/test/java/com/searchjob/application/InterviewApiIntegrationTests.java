package com.searchjob.application;

import com.searchjob.application.domain.Interview;
import com.searchjob.application.infrastructure.messaging.ApplicationOutboxPublisher;
import com.searchjob.application.infrastructure.messaging.ApplicationCdcProjector;
import com.searchjob.application.infrastructure.messaging.InterviewCdcProjector;
import com.searchjob.application.infrastructure.search.*;
import com.searchjob.application.infrastructure.storage.ResumeStorage;
import com.searchjob.application.usecase.gateway.*;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

/** Real PostgreSQL transactions/locks and real Elasticsearch, isolated from all development data.
 * CDC envelopes are fed explicitly so no broker/SMTP credentials are needed by this suite. */
@EnabledIfEnvironmentVariable(named="INTERVIEW_TEST_DB_URL", matches=".+")
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT, properties={
        "spring.config.import=", "application.cqrs.consumer-enabled=false", "app.storage.enabled=false",
        "jwt.secret=interview-qa-signing-secret-with-more-than-32-bytes!", "spring.kafka.bootstrap-servers=127.0.0.1:1",
        "clients.jobs.service-token=interview-qa-grpc-service-token-at-least-32-characters", "clients.jobs.plaintext=true",
        "clients.profile.service-token=interview-qa-grpc-service-token-at-least-32-characters", "clients.profile.plaintext=true",
        "cloudinary.cloud-name=qa", "cloudinary.api-key=qa", "cloudinary.api-secret=qa"})
class InterviewApiIntegrationTests {
    static final String SECRET = "interview-qa-signing-secret-with-more-than-32-bytes!";
    static final String PREFIX = "interview_qa_" + UUID.randomUUID().toString().replace("-", "");
    static final UUID CANDIDATE = UUID.randomUUID(), RECRUITER = UUID.randomUUID(), COMPANY = UUID.randomUUID(), OTHER = UUID.randomUUID(), OTHER_COMPANY = UUID.randomUUID();
    static final Instant NOW = Instant.parse("2026-12-11T05:00:00Z");
    static final AtomicReference<Instant> TIME = new AtomicReference<>(NOW);
    static final AtomicLong LSN = new AtomicLong(1);
    @DynamicPropertySource static void configuration(DynamicPropertyRegistry p) {
        String url = System.getenv("INTERVIEW_TEST_DB_URL");
        if (url == null || !url.matches("jdbc:postgresql://[^/]+/application_qa[a-zA-Z0-9_]*(\\?.*)?"))
            throw new IllegalStateException("Refusing to run interview fixtures outside application_qa databases");
        p.add("spring.datasource.url", () -> url); p.add("spring.flyway.url", () -> url);
        p.add("spring.datasource.username", () -> "postgres"); p.add("spring.flyway.user", () -> "postgres");
        p.add("spring.datasource.password", () -> "interview_qa_only"); p.add("spring.flyway.password", () -> "interview_qa_only");
        p.add("application.cqrs.elasticsearch-url", () -> System.getenv().getOrDefault("INTERVIEW_TEST_ELASTICSEARCH_URL", "http://localhost:9200"));
        p.add("application.cqrs.applications-index", () -> PREFIX + "_applications"); p.add("application.cqrs.history-index", () -> PREFIX + "_history");
        p.add("application.cqrs.interviews-index", () -> PREFIX + "_interviews"); p.add("application.cqrs.interview-history-index", () -> PREFIX + "_interview_history");
    }
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper mapper;
    @Autowired InterviewSearch projection;
    @Autowired InterviewCdcProjector interviewProjection;
    @Autowired ApplicationCdcProjector applicationProjection;
    @Autowired ElasticsearchProjectionClient elastic;
    @MockitoBean ProfileGateway profiles;
    @MockitoBean JobGateway jobs;
    @MockitoBean ResumeStorage storage;
    @MockitoBean ApplicationOutboxPublisher publisher;
    @MockitoBean Clock clock;
    @Value("${local.server.port}") int port;
    UUID application;
    String recruiter, candidate, otherRecruiter, otherCandidate;

    @BeforeEach void setup() {
        TIME.set(NOW); when(clock.instant()).thenAnswer(i -> TIME.get());
        jdbc.execute("ALTER TABLE application.outbox DROP CONSTRAINT IF EXISTS qa_fail_interview");
        jdbc.execute("TRUNCATE application.interview_requests,application.interview_history,application.interviews,application.status_history,application.applications,application.outbox CASCADE");
        recruiter = token(RECRUITER, "RECRUITER"); candidate = token(CANDIDATE, "CANDIDATE");
        otherRecruiter = token(OTHER, "RECRUITER"); otherCandidate = token(OTHER, "CANDIDATE");
        when(profiles.ownCompany(anyString())).thenAnswer(i -> i.getArgument(0).equals(otherRecruiter) ? OTHER_COMPANY : COMPANY);
        projection.initialize(); elastic.initialize();
        elastic.successful("POST", "/" + PREFIX + "_interviews," + PREFIX + "_interview_history/_delete_by_query?refresh=true", Map.of("query", Map.of("match_all", Map.of())));
        application = application(CANDIDATE);
    }
    UUID application(UUID candidate) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO application.applications(id,job_id,company_id,applicant_id,resume_id,resume_object_key,resume_file_name,resume_content_type,resume_size_bytes,resume_version,
            job_snapshot,applicant_snapshot,status,created_at,updated_at,version)
            VALUES (?,?,?,?,?,'qa/cv','cv.pdf','application/pdf',100,1,CAST(? AS jsonb),CAST(? AS jsonb),'shortlisted',now(),now(),0)
            """, id, UUID.randomUUID(), COMPANY, candidate, UUID.randomUUID(), "{\"title\":\"Accountant\",\"companyName\":\"QA Company\"}", "{\"fullName\":\"Candidate\",\"email\":\"candidate@example.test\"}");
        return id;
    }
    String token(UUID id, String role) {
        return "Bearer " + Jwts.builder().subject(id.toString()).claim("roles", List.of(role)).claim("permissions",
                        role.equals("CANDIDATE") ? List.of("application:create", "application:read", "application:delete") : List.of("application:read", "application:update"))
                .expiration(Date.from(Instant.now().plusSeconds(3600))).signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
    }
    record Reply(int status, JsonNode body) {}
    Reply request(String method, String path, String bearer, Object body, String key) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/" + path)).header("Content-Type", "application/json");
        if (bearer != null) builder.header("Authorization", bearer);
        if (key != null) builder.header("Idempotency-Key", key);
        var result = HttpClient.newHttpClient().send(builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body))).build(), HttpResponse.BodyHandlers.ofString());
        return new Reply(result.statusCode(), mapper.readTree(result.body()));
    }
    Map<String, Object> createBody(UUID app, boolean send) {
        return Map.of("applicationId", app, "round", "Technical", "startTime", NOW.plusSeconds(3600), "endTime", NOW.plusSeconds(7200),
                "mode", "online", "meetingUrl", "https://meet.example.test/room", "sendInvitation", send, "interviewers", List.of("HR"));
    }
    JsonNode create(boolean send) throws Exception {
        var r = request("POST", "recruiter/interviews", recruiter, createBody(application, send), null);
        assertEquals(201, r.status(), r.body().toString()); assertTrue(r.body().has("id"), "Recruiter view must be flattened"); assertEquals("QA Company", r.body().path("company").path("name").asText()); return r.body();
    }
    String path(JsonNode interview) { return "recruiter/interviews/" + interview.path("id").asText(); }
    JsonNode respond(JsonNode interview, String response) throws Exception {
        var r = request("POST", "candidate/interviews/" + interview.path("id").asText() + "/respond", candidate,
                Map.of("version", interview.path("version").asLong(), "invitationRevision", interview.path("invitationRevision").asLong(), "response", response), null);
        assertEquals(200, r.status(), r.body().toString()); return r.body();
    }
    void project() {
        jdbc.query("SELECT to_jsonb(a)::text FROM application.applications a", rs -> {
            applicationProjection.project(mapper.writeValueAsString(Map.of("op", "c", "source", Map.of("schema", "application", "table", "applications", "lsn", LSN.incrementAndGet()),
                    "after", mapper.readTree(rs.getString(1)))));
        });
        for (String table : List.of("interviews", "interview_history")) {
            jdbc.query("SELECT id,document::text FROM application." + table, rs -> {
                interviewProjection.project(mapper.writeValueAsString(Map.of("op", "c", "source", Map.of("schema", "application", "table", table, "lsn", LSN.incrementAndGet()),
                        "after", Map.of("id", rs.getString(1), "document", rs.getString(2)))));
            });
        }
        elastic.successful("POST", "/" + PREFIX + "_interviews," + PREFIX + "_interview_history," + PREFIX + "_applications/_refresh", null);
    }

    @Test void draftSendRespondAndCompanyIsolation() throws Exception {
        var d = create(false); project();
        assertEquals(404, request("GET", "candidate/interviews/" + d.path("id").asText(), candidate, null, null).status());
        assertEquals("shortlisted", jdbc.queryForObject("SELECT status FROM application.applications WHERE id=?", String.class, application));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM application.outbox", Integer.class));
        var sent = request("POST", path(d) + "/send-invitation", recruiter, Map.of("version", d.path("version").asLong()), "send-one");
        assertEquals(200, sent.status()); assertEquals("pending", sent.body().path("invitationStatus").asText());
        assertEquals("interview_scheduled", jdbc.queryForObject("SELECT status FROM application.applications WHERE id=?", String.class, application));
        project();
        assertEquals(404, request("GET", path(d), otherRecruiter, null, null).status());
        assertEquals(404, request("GET", "candidate/interviews/" + d.path("id").asText(), otherCandidate, null, null).status());
        var accepted = respond(sent.body(), "accepted"); assertFalse(accepted.has("resultNote"));
        var repeated = request("POST", "candidate/interviews/" + d.path("id").asText() + "/respond", candidate,
                Map.of("version", accepted.path("version").asLong(), "invitationRevision", 1, "response", "accepted"), null);
        assertEquals(409, repeated.status());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM application.outbox WHERE event_type='interview.invited'", Integer.class));
    }
    @Test void rescheduleRejectsOldRevisionAndCancellationDoesNotRejectApplication() throws Exception {
        var accepted = respond(create(true), "accepted");
        var changed = request("PATCH", path(accepted), recruiter, Map.of("version", accepted.path("version").asLong(), "mode", "offline", "location", "Office"), null);
        assertEquals(200, changed.status()); assertEquals(2, changed.body().path("invitationRevision").asInt()); assertEquals("pending", changed.body().path("invitationStatus").asText());
        assertFalse(changed.body().has("meetingUrl"), "Inapplicable optional fields must be omitted, not serialized as null");
        var stale = request("POST", "candidate/interviews/" + accepted.path("id").asText() + "/respond", candidate,
                Map.of("version", changed.body().path("version").asLong(), "invitationRevision", 1, "response", "accepted"), null);
        assertEquals(409, stale.status()); assertEquals("STALE_INVITATION", stale.body().path("error").path("code").asText());
        var declined = respond(changed.body(), "declined");
        var cancelled = request("POST", path(declined) + "/cancel", recruiter, Map.of("version", declined.path("version").asLong(), "reason", "Recruiter unavailable"), null);
        assertEquals(200, cancelled.status()); assertEquals("interview_scheduled", jdbc.queryForObject("SELECT status FROM application.applications WHERE id=?", String.class, application));
        project(); assertEquals(5, request("GET", path(declined) + "/history", recruiter, null, null).body().path("items").size());
    }
    @Test void resultsStayPrivateAndNextRoundIsIndependent() throws Exception {
        var accepted = respond(create(true), "accepted");
        var body = Map.of("version", accepted.path("version").asLong(), "result", "need_more", "note", "PRIVATE ASSESSMENT");
        assertEquals(409, request("PUT", path(accepted) + "/result", recruiter, body, null).status());
        TIME.set(NOW.plusSeconds(7200));
        var result = request("PUT", path(accepted) + "/result", recruiter, body, "result-one");
        assertEquals(200, result.status()); assertEquals("completed", result.body().path("status").asText());
        assertEquals("PRIVATE ASSESSMENT", result.body().path("resultNote").asText()); project();
        var candidateView = request("GET", "candidate/interviews/" + accepted.path("id").asText(), candidate, null, null);
        assertEquals(200, candidateView.status()); assertFalse(candidateView.body().toString().contains("PRIVATE")); assertFalse(candidateView.body().has("resultNote"));
        assertFalse(request("GET", "candidate/interviews", candidate, null, null).body().toString().contains("PRIVATE"));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM application.outbox WHERE payload::text LIKE '%PRIVATE%'", Integer.class));
        assertEquals("interview_scheduled", jdbc.queryForObject("SELECT status FROM application.applications WHERE id=?", String.class, application));
        var next = new HashMap<>(createBody(application, true)); next.put("startTime", NOW.plusSeconds(10800)); next.put("endTime", NOW.plusSeconds(14400)); next.put("round", "HR");
        assertEquals(201, request("POST", "recruiter/interviews", recruiter, next, null).status());
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM application.interviews", Integer.class));
        project();
        assertEquals(2, request("GET", "recruiter/applications/" + application + "/interviews", recruiter, null, null).body().path("items").size());
    }
    @Test void concurrentTimeConflictAndIdempotencyAreEnforcedByDatabaseTransactions() throws Exception {
        UUID second = application(CANDIDATE);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var gate = new CountDownLatch(1);
            var a = pool.submit(() -> { gate.await(); return request("POST", "recruiter/interviews", recruiter, createBody(application, true), "first"); });
            var b = pool.submit(() -> { gate.await(); return request("POST", "recruiter/interviews", recruiter, createBody(second, true), "second"); });
            gate.countDown();
            var responses = List.of(a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS));
            assertEquals(List.of(201, 409), responses.stream().map(Reply::status).sorted().toList());
            assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM application.interviews", Integer.class));
        }
        var body = createBody(application(OTHER), false);
        var first = request("POST", "recruiter/interviews", recruiter, body, "retry-key");
        var retry = request("POST", "recruiter/interviews", recruiter, body, "retry-key");
        assertEquals(first.body(), retry.body());
        assertEquals(409, request("POST", "recruiter/interviews", recruiter, createBody(second, false), "retry-key").status());
        var joined = new HashMap<>(body); joined.put("interviewers", List.of("HR, Team"));
        var separate = new HashMap<>(body); separate.put("interviewers", List.of("HR", "Team"));
        assertEquals(201, request("POST", "recruiter/interviews", recruiter, joined, "distinct-lists").status());
        assertEquals(409, request("POST", "recruiter/interviews", recruiter, separate, "distinct-lists").status());
    }
    @Test void rejectionCancelsOutstandingAppointmentAndRollsBackIfOutboxFails() throws Exception {
        var sent = create(true);
        jdbc.execute("ALTER TABLE application.outbox ADD CONSTRAINT qa_fail_interview CHECK (event_type <> 'interview.cancelled') NOT VALID");
        var failed = request("PATCH", "applications/" + application + "/status", recruiter, Map.of("status", "rejected", "version", 1), null);
        assertEquals(409, failed.status());
        assertEquals("interview_scheduled", jdbc.queryForObject("SELECT status FROM application.applications WHERE id=?", String.class, application));
        assertEquals("scheduled", jdbc.queryForObject("SELECT status FROM application.interviews WHERE id=?", String.class, UUID.fromString(sent.path("id").asText())));
        jdbc.execute("ALTER TABLE application.outbox DROP CONSTRAINT qa_fail_interview");
        assertEquals(200, request("PATCH", "applications/" + application + "/status", recruiter, Map.of("status", "rejected", "version", 1), null).status());
        assertEquals("cancelled", jdbc.queryForObject("SELECT status FROM application.interviews WHERE id=?", String.class, UUID.fromString(sent.path("id").asText())));
    }
    @Test void failedInvitationRollsBackApplicationHistoryAppointmentAndIdempotencyKey() throws Exception {
        jdbc.execute("ALTER TABLE application.outbox ADD CONSTRAINT qa_fail_interview CHECK (event_type <> 'interview.invited') NOT VALID");
        assertEquals(409, request("POST", "recruiter/interviews", recruiter, createBody(application, true), "rollback-key").status());
        assertEquals("shortlisted", jdbc.queryForObject("SELECT status FROM application.applications WHERE id=?", String.class, application));
        for (String table : List.of("interviews", "interview_history", "status_history", "outbox", "interview_requests"))
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM application." + table, Integer.class));
        jdbc.execute("ALTER TABLE application.outbox DROP CONSTRAINT qa_fail_interview");
        assertEquals(201, request("POST", "recruiter/interviews", recruiter, createBody(application, true), "rollback-key").status());
    }
    @Test void simultaneousRetriesCreateOneAppointmentAndCandidateWithdrawalCancelsIt() throws Exception {
        JsonNode sent;
        try (var pool = Executors.newFixedThreadPool(2)) {
            var gate = new CountDownLatch(1);
            Callable<Reply> call = () -> { gate.await(); return request("POST", "recruiter/interviews", recruiter, createBody(application, true), "same-request"); };
            var a = pool.submit(call); var b = pool.submit(call); gate.countDown();
            var first = a.get(30, TimeUnit.SECONDS); var second = b.get(30, TimeUnit.SECONDS);
            assertEquals(201, first.status()); assertEquals(201, second.status()); assertEquals(first.body(), second.body()); sent = first.body();
        }
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM application.interviews", Integer.class));
        assertEquals(200, request("POST", "applications/" + application + "/withdraw", candidate, Map.of("version", 1, "reason", "Accepted another position"), null).status());
        assertEquals("cancelled", jdbc.queryForObject("SELECT status FROM application.interviews WHERE id=?", String.class, UUID.fromString(sent.path("id").asText())));
        assertEquals(409, request("POST", "candidate/interviews/" + sent.path("id").asText() + "/respond", candidate,
                Map.of("version", sent.path("version").asLong() + 1, "invitationRevision", 1, "response", "accepted"), null).status());
    }
    @Test void dateFiltersUseLocalDaysAndIncludeAppointmentsCrossingMidnight() throws Exception {
        var body = new HashMap<>(createBody(application, true));
        body.put("startTime", "2026-12-12T16:30:00Z"); body.put("endTime", "2026-12-12T17:30:00Z");
        assertEquals(201, request("POST", "recruiter/interviews", recruiter, body, null).status());
        project();
        var page = request("GET", "candidate/interviews?from=2026-12-13&to=2026-12-13&pageSize=1", candidate, null, null);
        assertEquals(1, page.body().path("items").size()); assertEquals(1, page.body().path("meta").path("totalItems").asInt());
        assertEquals(1, page.body().path("meta").path("page").asInt());
        assertEquals(0, request("GET", "candidate/interviews?from=2026-12-14", candidate, null, null).body().path("items").size());
        assertEquals(0, request("GET", "candidate/interviews?page=2&pageSize=1", candidate, null, null).body().path("items").size());
    }
    @Test void validationPermissionsAndSwaggerExposeTheContract() throws Exception {
        assertEquals(401, request("GET", "candidate/interviews", null, null, null).status());
        assertEquals(403, request("POST", "recruiter/interviews", candidate, createBody(application, true), null).status());
        assertEquals(422, request("POST", "recruiter/interviews", recruiter, Map.of(), null).status());
        assertEquals(422, request("GET", "candidate/interviews?from=2027-02-01&to=2027-01-01", candidate, null, null).status());
        // Resolve the docs outside /api/v1 explicitly.
        var raw = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v3/api-docs")).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, raw.statusCode()); var doc = mapper.readTree(raw.body());
        assertTrue(doc.path("paths").has("/api/v1/candidate/interviews/{interviewId}/respond"));
        assertTrue(doc.path("paths").has("/api/v1/recruiter/interviews/{interviewId}/result"));
        assertFalse(doc.path("components").path("schemas").path("CandidateInterview").path("properties").has("resultNote"));
        assertTrue(doc.path("components").path("schemas").path("RecruiterInterview").path("properties").has("resultNote"));
        for (var entry : doc.path("paths").properties()) {
            if (!entry.getKey().contains("/interviews")) continue;
            for (var operation : entry.getValue().properties()) {
                String success = entry.getKey().equals("/api/v1/recruiter/interviews") && operation.getKey().equals("post") ? "201" : "200";
                assertTrue(operation.getValue().path("responses").path(success).path("content").has("application/json"),
                        operation.getKey() + " " + entry.getKey() + " must document its successful JSON response");
            }
        }
        java.nio.file.Files.writeString(java.nio.file.Path.of("target/interviews.openapi.json"), raw.body());
    }
    @AfterAll static void cleanup(@Autowired ElasticsearchProjectionClient elastic) {
        for (String suffix : List.of("_applications", "_history", "_interviews", "_interview_history")) elastic.request("DELETE", "/" + PREFIX + suffix, null);
    }
}
