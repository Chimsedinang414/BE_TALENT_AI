package com.searchjob.jobpostingservice;

import com.searchjob.job.grpc.JobServiceGrpc;
import com.searchjob.job.grpc.JobServiceOuterClass.*;
import com.searchjob.jobpostingservice.infrastructure.configuration.GrpcServerConfig;
import com.sun.net.httpserver.HttpServer;
import io.grpc.*;
import io.grpc.netty.shaded.io.grpc.netty.*;
import io.grpc.stub.MetadataUtils;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import java.io.File;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

@org.springframework.test.context.TestPropertySource(properties = {"jobs.cqrs.read-store=postgres", "jobs.cqrs.consumer-enabled=false"})
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class JobGrpcIntegrationTests {
    static final String TOKEN = "job-grpc-integration-service-token-32-characters";
    static final UUID COMPANY = UUID.fromString("d1000000-0000-0000-0000-000000000001");
    static final UUID USER = UUID.fromString("d2000000-0000-0000-0000-000000000001");
    static final JobRestApiIntegrationTests.MutableClock CLOCK = new JobRestApiIntegrationTests.MutableClock();
    static final AtomicInteger COMPANY_CALLS = new AtomicInteger();
    static volatile int companyHttpStatus = 200;
    static volatile String companyName = "Contract Company";
    static final HttpServer COMPANY_SERVER;
    static {
        try {
            COMPANY_SERVER = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            COMPANY_SERVER.createContext("/api/v1/companies/", exchange -> {
                COMPANY_CALLS.incrementAndGet();
                byte[] body = ("{\"data\":{\"id\":\"" + COMPANY + "\",\"name\":\"" + companyName
                        + "\",\"verificationStatus\":\"VERIFIED\"}}").getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(companyHttpStatus, body.length);
                try (var output = exchange.getResponseBody()) { output.write(body); }
            });
            COMPANY_SERVER.start();
        } catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }
    @TestConfiguration(proxyBeanMethods = false)
    static class TimeConfig { @Bean @Primary Clock grpcClock() { return CLOCK; } }

    @DynamicPropertySource static void properties(DynamicPropertyRegistry r) {
        String url = System.getenv("DB_URL");
        if (url == null || !url.matches("jdbc:postgresql://[^/]+/jobs_qa[a-zA-Z0-9_]*(\\?.*)?"))
            throw new IllegalStateException("Use DB_URL with an isolated jobs_qa database for integration tests");
        r.add("spring.datasource.url", () -> url);
        r.add("jwt.secret", () -> "job-grpc-integration-jwt-secret-32-characters");
        r.add("clients.company.base-url", () -> "http://127.0.0.1:" + COMPANY_SERVER.getAddress().getPort());
        r.add("jobs.scheduling-enabled", () -> false);
        r.add("jobs.grpc.enabled", () -> true); r.add("jobs.grpc.host", () -> "127.0.0.1");
        r.add("jobs.grpc.port", () -> 0); r.add("jobs.grpc.service-token", () -> TOKEN);
        r.add("jobs.grpc.allow-plaintext", () -> false);
        r.add("jobs.grpc.tls-certificate", () -> "src/test/resources/grpc/test-cert.pem");
        r.add("jobs.grpc.tls-private-key", () -> "src/test/resources/grpc/test-key.pem");
    }

    @Autowired GrpcServerConfig server;
    @Autowired JdbcTemplate jdbc;
    @org.springframework.beans.factory.annotation.Value("${local.server.port}") int httpPort;
    ManagedChannel channel;
    JobServiceGrpc.JobServiceBlockingStub stub;
    UUID job;

    @BeforeEach void setup() throws Exception {
        CLOCK.now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        companyHttpStatus = 200; companyName = "Contract Company"; COMPANY_CALLS.set(0);
        jdbc.update("DELETE FROM jobs.job_posts WHERE company_id=?", COMPANY);
        jdbc.update("DELETE FROM jobs.company_visibility WHERE company_id=?", COMPANY);
        jdbc.update("INSERT INTO jobs.company_visibility(company_id,eligible,checked_at) VALUES (?,true,?)",
                COMPANY, Timestamp.from(CLOCK.instant().minusSeconds(864000)));
        job = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO jobs.job_posts(job_post_id,company_id,created_by,title,location,job_type,experience_level,
                post_status,deadline,published_at,category_id,description,requirements,work_mode,head_count,is_salary_negotiable)
                VALUES (?,?,?,'Contract Java Job','Da Nang','FULL_TIME','JUNIOR',
                'ACTIVE',?,?,(SELECT min(category_id) FROM jobs.job_categories),'Build systems','Java','REMOTE',1,true)
            """, job, COMPANY, USER, Timestamp.from(CLOCK.instant().plusSeconds(3600)), Timestamp.from(CLOCK.instant()));
        jdbc.update("INSERT INTO jobs.job_requirement_skills(job_post_id,skill_id) SELECT ?,min(skill_id) FROM jobs.skills",job);
        channel = NettyChannelBuilder.forAddress("localhost", server.port())
                .sslContext(GrpcSslContexts.forClient().trustManager(new File("src/test/resources/grpc/test-cert.pem")).build()).build();
        stub = authorized(TOKEN);
    }
    JobServiceGrpc.JobServiceBlockingStub authorized(String token) {
        Metadata headers = new Metadata();
        headers.put(Metadata.Key.of("authorization",Metadata.ASCII_STRING_MARSHALLER),"Bearer " + token);
        return JobServiceGrpc.newBlockingStub(channel).withInterceptors(MetadataUtils.newAttachHeadersInterceptor(headers))
                .withDeadlineAfter(5, TimeUnit.SECONDS);
    }
    @AfterEach void cleanup() throws Exception { channel.shutdownNow().awaitTermination(5,TimeUnit.SECONDS); }
    @AfterAll static void stopCompany() { COMPANY_SERVER.stop(0); }
    GetJobStatusResponse status() { return stub.getJobStatus(GetJobStatusRequest.newBuilder().setJobId(job.toString()).build()); }
    GetJobSnapshotResponse snapshot() { return stub.getJobSnapshot(GetJobSnapshotRequest.newBuilder().setJobId(job.toString()).build()); }
    void error(Status.Code expected, Runnable operation) {
        assertEquals(expected, assertThrows(StatusRuntimeException.class,operation::run).getStatus().getCode());
    }
    int publicStatus() throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:"+httpPort+"/api/v1/jobs/"+job))
                .GET().build(),HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    @Test void tlsStatusAndSnapshotMatchContractWithoutMutatingJob() throws Exception {
        var before = jdbc.queryForMap("SELECT version,updated_at,view_count FROM jobs.job_posts WHERE job_post_id=?",job);
        assertTrue(server.isRunning()); assertEquals(200,publicStatus());
        assertTrue(status().getIsAccepting()); assertEquals("active",status().getStatus());
        assertEquals(COMPANY.toString(),status().getCompanyId());
        assertEquals(USER.toString(),status().getRecruiterId());
        assertEquals(0,COMPANY_CALLS.get());
        var snapshot = snapshot();
        assertEquals("Contract Java Job",snapshot.getTitle()); assertEquals("Contract Company",snapshot.getCompanyName());
        assertEquals("Build systems", snapshot.getDescription()); assertEquals("Java", snapshot.getRequirements());
        assertEquals(jdbc.queryForObject("SELECT version FROM jobs.job_posts WHERE job_post_id=?", Long.class, job).longValue(), snapshot.getVersion());
        assertEquals("full_time",snapshot.getEmploymentType()); assertEquals("junior",snapshot.getExperienceLevel());
        assertEquals("Da Nang",snapshot.getLocation()); assertEquals(CLOCK.instant().toString(),snapshot.getSnapshotAt());
        assertEquals(jdbc.queryForList("SELECT skill_name FROM jobs.skills WHERE skill_id=(SELECT min(skill_id) FROM jobs.skills)",String.class),snapshot.getRequiredSkillsList());
        assertEquals(1,COMPANY_CALLS.get());
        assertEquals(before,jdbc.queryForMap("SELECT version,updated_at,view_count FROM jobs.job_posts WHERE job_post_id=?",job));
    }
    @Test void deadlineBoundaryMatchesRestWithoutWaitingForScheduler() throws Exception {
        jdbc.update("UPDATE jobs.job_posts SET deadline=? WHERE job_post_id=?",Timestamp.from(CLOCK.instant()),job);
        assertEquals("expired",status().getStatus()); assertFalse(status().getIsAccepting()); assertEquals(404,publicStatus());
        assertEquals(job.toString(),snapshot().getJobId());
    }
    @Test void pausedClosedAndExpiredRemainSnapshotReadable() throws Exception {
        for (String state : List.of("PAUSED","CLOSED","EXPIRED")) {
            jdbc.update("UPDATE jobs.job_posts SET post_status=? WHERE job_post_id=?",state,job);
            assertEquals(state.toLowerCase(Locale.ROOT),status().getStatus());
            assertFalse(status().getIsAccepting()); assertEquals(404,publicStatus());
            assertEquals(job.toString(),snapshot().getJobId());
        }
    }
    @Test void companyEligibilityMatchesRestAndDoesNotExpire() throws Exception {
        assertTrue(status().getIsAccepting()); // checked_at is ten days old; current policy has no TTL.
        jdbc.update("UPDATE jobs.company_visibility SET eligible=false WHERE company_id=?",COMPANY);
        assertFalse(status().getIsAccepting()); assertEquals(404,publicStatus());
        jdbc.update("DELETE FROM jobs.company_visibility WHERE company_id=?",COMPANY);
        assertFalse(status().getIsAccepting());
    }
    @Test void draftsReturnStatusButCannotProduceSnapshots() {
        jdbc.update("UPDATE jobs.job_posts SET post_status='DRAFT',deadline=null,published_at=null WHERE job_post_id=?",job);
        assertEquals("draft",status().getStatus()); assertEquals("",status().getExpiresAt());
        assertFalse(status().getIsAccepting()); error(Status.Code.FAILED_PRECONDITION,this::snapshot);
        assertEquals(0,COMPANY_CALLS.get());
    }
    @Test void missingDeletedAndMalformedIdsHavePreciseErrors() {
        error(Status.Code.NOT_FOUND,()->stub.getJobStatus(GetJobStatusRequest.newBuilder().setJobId(UUID.randomUUID().toString()).build()));
        for (String id : List.of("", "bad-id", "1-1-1-1-1")) {
            error(Status.Code.INVALID_ARGUMENT,()->stub.getJobStatus(GetJobStatusRequest.newBuilder().setJobId(id).build()));
            error(Status.Code.INVALID_ARGUMENT,()->stub.getJobSnapshot(GetJobSnapshotRequest.newBuilder().setJobId(id).build()));
        }
        jdbc.update("UPDATE jobs.job_posts SET is_deleted=true,deleted_at=now() WHERE job_post_id=?",job);
        error(Status.Code.NOT_FOUND,this::status); error(Status.Code.NOT_FOUND,this::snapshot);
    }
    @Test void companyOutageFailsSnapshotButDoesNotChangeEligibility() {
        companyHttpStatus=503; assertTrue(status().getIsAccepting());
        error(Status.Code.UNAVAILABLE,this::snapshot);
        companyHttpStatus=200; companyName=""; error(Status.Code.UNAVAILABLE,this::snapshot);
    }
    @Test void missingAndWrongServiceTokensAreRejectedBeforeQueries() {
        error(Status.Code.UNAUTHENTICATED,()->JobServiceGrpc.newBlockingStub(channel).withDeadlineAfter(2,TimeUnit.SECONDS)
                .getJobStatus(GetJobStatusRequest.newBuilder().setJobId(job.toString()).build()));
        error(Status.Code.UNAUTHENTICATED,()->authorized(TOKEN+"wrong").getJobSnapshot(
                GetJobSnapshotRequest.newBuilder().setJobId(job.toString()).build()));
        assertEquals(0,COMPANY_CALLS.get());
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="RUN_APPLICATION_JOB_CONTRACT", matches="true")
    void compiledApplicationClientCallsTheRealJobServer() throws Exception {
        // Load the actual consumer class, sharing generated wire types with this test's classloader.
        // Build Application first; this opt-in avoids making Job's independent build require a sibling artifact.
        var classes = new File("../application-service/target/classes");
        assertTrue(classes.isDirectory(),"Build Application before the cross-service contract check");
        try (var loader = new URLClassLoader(new URL[]{classes.toURI().toURL()},getClass().getClassLoader())) {
            var type = loader.loadClass("com.searchjob.application.client.JobClient");
            Object client = type.getConstructor(String.class,int.class,String.class,boolean.class,String.class,Duration.class)
                    .newInstance("localhost",server.port(),TOKEN,false,"src/test/resources/grpc/test-cert.pem",Duration.ofSeconds(3));
            try {
                var status = (GetJobStatusResponse) type.getMethod("status",UUID.class).invoke(client,job);
                var snapshot = (GetJobSnapshotResponse) type.getMethod("snapshot",UUID.class).invoke(client,job);
                assertTrue(status.getIsAccepting()); assertEquals(job.toString(),snapshot.getJobId());
                assertEquals("Contract Company",snapshot.getCompanyName());
                jdbc.update("UPDATE jobs.job_posts SET post_status='CLOSED' WHERE job_post_id=?",job);
                assertFalse(((GetJobStatusResponse)type.getMethod("status",UUID.class).invoke(client,job)).getIsAccepting());
            } finally { type.getMethod("close").invoke(client); }
        }
    }
}
