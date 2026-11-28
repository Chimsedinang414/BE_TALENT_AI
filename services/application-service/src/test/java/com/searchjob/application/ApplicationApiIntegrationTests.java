package com.searchjob.application;

import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import com.cloudinary.Api;
import com.searchjob.application.infrastructure.messaging.ApplicationOutboxPublisher;
import com.cloudinary.api.ApiResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import java.io.IOException;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import com.searchjob.job.grpc.JobServiceGrpc;
import com.searchjob.job.grpc.JobServiceOuterClass.*;
import com.sun.net.httpserver.*;
import io.grpc.*;
import io.grpc.stub.StreamObserver;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import tools.jackson.databind.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ApplicationApiIntegrationTests {
    static final String SECRET = "application-tests-jwt-signing-secret-at-least-32-bytes!";
    static final String SERVICE_TOKEN = "application-tests-grpc-service-token-32-characters";
    static final UUID USER = UUID.fromString("c1000000-0000-0000-0000-000000000001");
    static final UUID OTHER_USER = UUID.fromString("c1000000-0000-0000-0000-000000000002");
    static final UUID RECRUITER = UUID.fromString("c2000000-0000-0000-0000-000000000001");
    static final UUID OTHER_RECRUITER = UUID.fromString("c2000000-0000-0000-0000-000000000002");
    static final UUID COMPANY = UUID.fromString("c3000000-0000-0000-0000-000000000001");
    static final UUID OTHER_COMPANY = UUID.fromString("c3000000-0000-0000-0000-000000000002");
    static final UUID JOB = UUID.fromString("c4000000-0000-0000-0000-000000000001");
    static final UUID RESUME = UUID.fromString("c5000000-0000-0000-0000-000000000001");
    static final byte[] PDF = "%PDF-1.4 test application resume".getBytes(StandardCharsets.UTF_8);
    static final String SOURCE = "searchjob/resumes/" + USER + "/1-resume.pdf";
    static final String SOURCE_URL = "https://res.cloudinary.com/test-cloud/raw/upload/v1/" + SOURCE;
    static final Map<String,byte[]> OBJECTS = new ConcurrentHashMap<>();
    static volatile boolean accepting = true;
    static volatile int jobFailure = 0, remoteFailure = 0;
    static volatile boolean wrongResumeOwner = false, sourceMetadataMismatch = false, profileIncomplete = false;
    static volatile boolean storageFailure = false;
    static volatile boolean emptyDetails = false;
    static volatile int detailsFailure = 0;
    static final AtomicInteger STATUS_CALLS = new AtomicInteger();
    static volatile boolean closeAfterCopy = false;
    static final HttpServer REMOTE;
    static final HttpServer MEDIA;
    static final Server JOB_SERVER;
    static final HttpClient HTTP = HttpClient.newHttpClient();
    static {
        try {
            REMOTE = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            REMOTE.createContext("/api/v1/", exchange -> {
                String path = exchange.getRequestURI().getPath();
                if (remoteFailure != 0) { send(exchange, remoteFailure, "application/json", "{}".getBytes(StandardCharsets.UTF_8)); return; }
                var claims = Jwts.parser().verifyWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).build()
                        .parseSignedClaims(exchange.getRequestHeaders().getFirst("Authorization").substring(7)).getPayload();
                String actor = claims.getSubject();
                String body;
                if (path.equals("/api/v1/recruiter/company")) {
                    UUID company = actor.equals(OTHER_RECRUITER.toString()) ? OTHER_COMPANY : COMPANY;
                    body = "{\"data\":{\"id\":\"" + company + "\"}}";
                } else if (path.equals("/api/v1/candidate/profile")) {
                    body = "{\"success\":true,\"data\":{\"userId\":\"" + actor + "\",\"fullName\":\"" + (profileIncomplete ? "" : "Candidate")
                            + "\",\"email\":\"candidate@example.com\",\"phone\":\"0900000000\",\"avatarUrl\":\"https://res.cloudinary.com/test-cloud/image/upload/avatar.jpg\",\"skills\":[\"Java\"],\"yearsOfExperience\":2}}";
                } else if (List.of("/api/v1/candidate/education", "/api/v1/candidate/experience", "/api/v1/candidate/certificates").contains(path)) {
                    if (detailsFailure != 0) { send(exchange, detailsFailure, "application/json", "{}".getBytes(StandardCharsets.UTF_8)); return; }
                    String item = switch (path) {
                        case "/api/v1/candidate/education" -> "\"school\":\"University\",\"degree\":\"Bachelor\",\"isStudying\":false";
                        case "/api/v1/candidate/experience" -> "\"company\":\"Previous Company\",\"title\":\"Developer\",\"current\":true";
                        default -> "\"name\":\"Java Certificate\",\"issuer\":\"Issuer\",\"credentialUrl\":\"https://example.com/credential\"";
                    };
                    body = "{\"data\":{\"items\":[" + (emptyDetails ? "" : "{\"id\":\"detail-1\",\"userId\":\"" + actor + "\"," + item + "}") + "]}}";
                } else if (path.equals("/api/v1/cvs/" + RESUME) && actor.equals(USER.toString())) {
                    body = "{\"success\":true,\"data\":{\"id\":\"" + RESUME + "\",\"userId\":\"" + (wrongResumeOwner ? OTHER_USER : USER)
                            + "\",\"fileUrl\":\"" + SOURCE_URL + "\",\"storageProvider\":\"CLOUDINARY\",\"cloudinaryPublicId\":\"" + SOURCE
                            + "\",\"fileName\":\"resume.pdf\",\"contentType\":\"application/pdf\",\"sizeBytes\":"
                            + (sourceMetadataMismatch ? PDF.length + 1 : PDF.length) + ",\"version\":1}}";
                } else { send(exchange,404,"application/json", "{}".getBytes(StandardCharsets.UTF_8)); return; }
                send(exchange,200,"application/json",body.getBytes(StandardCharsets.UTF_8));
            });
            REMOTE.start();
            MEDIA = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
            MEDIA.createContext("/", exchange -> {
                byte[] body = OBJECTS.get(exchange.getRequestURI().getPath().substring(1));
                if (body == null) send(exchange,404,"application/json",new byte[0]);
                else send(exchange,200,"application/pdf",body);
            });
            MEDIA.start();
            ServerInterceptor credential = new ServerInterceptor() {
                @Override public <Q,R> ServerCall.Listener<Q> interceptCall(ServerCall<Q,R> call, Metadata headers, ServerCallHandler<Q,R> next) {
                    if (!("Bearer " + SERVICE_TOKEN).equals(headers.get(Metadata.Key.of("authorization",Metadata.ASCII_STRING_MARSHALLER)))) {
                        call.close(Status.UNAUTHENTICATED,new Metadata()); return new ServerCall.Listener<>() {};
                    }
                    return next.startCall(call,headers);
                }
            };
            JOB_SERVER = ServerBuilder.forPort(0).addService(ServerInterceptors.intercept(new JobServiceGrpc.JobServiceImplBase() {
                @Override public void getJobStatus(GetJobStatusRequest request, StreamObserver<GetJobStatusResponse> observer) {
                    STATUS_CALLS.incrementAndGet();
                    if (jobFailure != 0) { observer.onError(Status.fromCodeValue(jobFailure).asRuntimeException()); return; }
                    if (!JOB.toString().equals(request.getJobId())) { observer.onError(Status.NOT_FOUND.asRuntimeException()); return; }
                    observer.onNext(GetJobStatusResponse.newBuilder().setJobId(request.getJobId()).setCompanyId(COMPANY.toString())
                            .setStatus(accepting?"active":"closed").setIsAccepting(accepting).build()); observer.onCompleted();
                }
                @Override public void getJobSnapshot(GetJobSnapshotRequest request, StreamObserver<GetJobSnapshotResponse> observer) {
                    observer.onNext(GetJobSnapshotResponse.newBuilder().setJobId(request.getJobId()).setCompanyId(COMPANY.toString())
                            .setTitle("Java Developer").setCompanyName("Company").setLocation("Da Nang").setEmploymentType("full_time")
                            .setExperienceLevel("junior").addRequiredSkills("Java").setSnapshotAt(Instant.now().toString()).build()); observer.onCompleted();
                }
            },credential)).build().start();
        } catch(Exception e) { throw new ExceptionInInitializerError(e); }
    }
    static void send(HttpExchange exchange,int code,String contentType,byte[] body) throws java.io.IOException {
        exchange.getResponseHeaders().set("Content-Type",contentType); exchange.sendResponseHeaders(code,body.length);
        try(var out=exchange.getResponseBody()) { out.write(body); }
    }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", ApplicationApiIntegrationTests::qaUrl);
        r.add("spring.datasource.username", () -> requiredEnv("APP_TEST_DB_USER"));
        r.add("spring.datasource.password", () -> requiredEnv("APP_TEST_DB_PASSWORD"));
        r.add("spring.flyway.user", () -> requiredEnv("APP_TEST_DB_USER"));
        r.add("spring.flyway.password", () -> requiredEnv("APP_TEST_DB_PASSWORD"));
        r.add("jwt.secret",()->SECRET); r.add("clients.profile-url",()->"http://127.0.0.1:"+REMOTE.getAddress().getPort());
        r.add("clients.company-url",()->"http://127.0.0.1:"+REMOTE.getAddress().getPort());
        r.add("clients.jobs.host",()->"127.0.0.1"); r.add("clients.jobs.port",JOB_SERVER::getPort);
        r.add("clients.jobs.service-token",()->SERVICE_TOKEN); r.add("clients.jobs.plaintext",()->true);
        r.add("clients.jobs.timeout",()->"PT1S");
        r.add("cloudinary.cloud-name",()->"test-cloud");
        r.add("cloudinary.api-key",()->"fixture-key"); r.add("cloudinary.api-secret",()->"fixture-secret");
        r.add("cloudinary.folder-prefix",()->"searchjob");
    }
    static String requiredEnv(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalStateException("Set " + name + " for an isolated disposable QA database");
        return value;
    }
    static String qaUrl() {
        String value = requiredEnv("APP_TEST_DB_URL");
        if (!value.matches("jdbc:postgresql://[^/]+/application_qa[a-zA-Z0-9_]*(\\?.*)?"))
            throw new IllegalStateException("QA database name must start with application_qa; refusing destructive fixture resets");
        return value;
    }
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper mapper;
    @MockitoBean Cloudinary cloudinary;
    // These tests verify persisted outbox events, independently of a running Kafka broker.
    @MockitoBean ApplicationOutboxPublisher outboxPublisher;
    @Value("${local.server.port}") int port;
    String candidate,recruiter,otherCandidate,otherRecruiter;
    @BeforeEach void setup() throws Exception {
        jdbc.execute("ALTER TABLE application.outbox DROP CONSTRAINT IF EXISTS qa_fail_event");
        jdbc.update("DELETE FROM application.status_history"); jdbc.update("DELETE FROM application.applications"); jdbc.update("DELETE FROM application.outbox");
        accepting=true; jobFailure=0; remoteFailure=0; storageFailure=false; closeAfterCopy=false;
        wrongResumeOwner=false; sourceMetadataMismatch=false; profileIncomplete=false; STATUS_CALLS.set(0);
        emptyDetails=false; detailsFailure=0;
        OBJECTS.clear(); OBJECTS.put(SOURCE,PDF.clone());
        var uploader = mock(Uploader.class);
        var api = mock(Api.class);
        when(cloudinary.uploader()).thenReturn(uploader);
        when(cloudinary.api()).thenReturn(api);
        when(uploader.upload(any(), anyMap())).thenAnswer(invocation -> {
            if (storageFailure || !SOURCE_URL.equals(invocation.getArgument(0)) || !OBJECTS.containsKey(SOURCE))
                throw new IOException("Source unavailable");
            Map<String,Object> options = invocation.getArgument(1);
            assertEquals("raw",options.get("resource_type")); assertEquals("authenticated",options.get("type"));
            assertEquals(false,options.get("overwrite"));
            String key = options.get("public_id").toString();
            OBJECTS.put(key,OBJECTS.get(SOURCE).clone());
            if (closeAfterCopy) accepting=false;
            return Map.of("public_id",key,"resource_type","raw","type","authenticated","bytes",PDF.length);
        });
        when(uploader.destroy(anyString(),anyMap())).thenAnswer(invocation -> {
            OBJECTS.remove(invocation.getArgument(0)); return Map.of("result","ok");
        });
        when(api.resource(anyString(),anyMap())).thenAnswer(invocation -> {
            if (storageFailure || !OBJECTS.containsKey(invocation.getArgument(0))) throw new IOException("Missing snapshot");
            return mock(ApiResponse.class);
        });
        when(api.ping(anyMap())).thenAnswer(invocation -> {
            if (storageFailure) throw new IOException("Cloudinary unavailable");
            return mock(ApiResponse.class);
        });
        when(cloudinary.privateDownload(anyString(),isNull(),anyMap())).thenAnswer(invocation ->
                "http://127.0.0.1:"+MEDIA.getAddress().getPort()+"/"+invocation.getArgument(0)+"?signature=fixture");
        candidate=token(USER,"CANDIDATE",List.of("application:create","application:read","application:delete"));
        recruiter=token(RECRUITER,"RECRUITER",List.of("application:read","application:update"));
        otherCandidate=token(OTHER_USER,"CANDIDATE",List.of("application:*"));
        otherRecruiter=token(OTHER_RECRUITER,"RECRUITER",List.of("application:*"));
    }
    @AfterEach void cleanup() { jdbc.execute("ALTER TABLE application.outbox DROP CONSTRAINT IF EXISTS qa_fail_event"); }
    @AfterAll static void close() throws Exception {
        REMOTE.stop(0); MEDIA.stop(0); JOB_SERVER.shutdownNow().awaitTermination(5,TimeUnit.SECONDS);
    }
    String token(UUID user,String role,List<String> permissions) {
        return Jwts.builder().subject(user.toString()).claim("roles",List.of(role)).claim("permissions",permissions)
                .expiration(Date.from(Instant.now().plusSeconds(3600))).signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
    }
    HttpResponse<String> request(String method,String path,String body,String bearer) throws Exception {
        var b=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path)).timeout(Duration.ofSeconds(20));
        if(bearer!=null) b.header("Authorization","Bearer "+bearer);
        if(body!=null) b.header("Content-Type","application/json");
        return HTTP.send(b.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString());
    }
    String submitBody() { return "{\"jobId\":\""+JOB+"\",\"resumeId\":\""+RESUME+"\",\"coverLetter\":\"Hello\"}"; }
    JsonNode data(HttpResponse<String> response,int expected) throws Exception {
        assertEquals(expected,response.statusCode(),response.body()); return mapper.readTree(response.body()).path("data");
    }
    JsonNode submit() throws Exception { return data(request("POST","/api/v1/applications",submitBody(),candidate),201); }
    String path(JsonNode app) { return "/api/v1/applications/"+app.path("id").asText(); }
    String updateBody(String status,long version) { return "{\"status\":\""+status+"\",\"version\":"+version+",\"note\":\"Reviewed\"}"; }
    void error(HttpResponse<String> r,int expected,String code) throws Exception {
        assertEquals(expected,r.statusCode(),r.body()); assertEquals(code,mapper.readTree(r.body()).path("error").path("code").asText());
    }
    long count(String table) { return jdbc.queryForObject("SELECT count(*) FROM application."+table,Long.class); }
    long snapshots() { return OBJECTS.keySet().stream().filter(p->p.startsWith("searchjob/applications/")).count(); }

    @Test void openApiPreservesApplicationRoutesAndSnapshotDocumentation() throws Exception {
        var response = request("GET", "/v3/api-docs", null, null);
        assertEquals(200, response.statusCode(), response.body());
        var document = mapper.readTree(response.body());
        assertTrue(document.path("paths").path("/api/v1/applications").has("post"));
        assertTrue(document.path("paths").path("/api/v1/applications/{id}/status").has("patch"));
        assertTrue(document.path("components").path("schemas").path("ApplicationView")
                .path("properties").path("applicantSnapshot").path("description").asText()
                .contains("current profile data is never substituted"));
    }

    @Test void submitSnapshotsAndDownloadSurviveOriginalDeletion() throws Exception {
        var app=submit(); assertEquals("submitted",app.path("status").asText()); assertEquals(0,app.path("version").asLong());
        assertEquals("Java Developer",app.path("jobSnapshot").path("title").asText());
        assertEquals("Candidate",app.path("applicantSnapshot").path("fullName").asText());
        assertFalse(app.has("resumeObjectKey")); assertEquals(1,count("applications")); assertEquals(1,count("status_history")); assertEquals(1,count("outbox"));
        OBJECTS.remove(SOURCE);
        var url=data(request("GET",path(app)+"/resume",null,recruiter),200).path("url").asText();
        assertTrue(url.contains("signature="));
        assertArrayEquals(PDF,HTTP.send(HttpRequest.newBuilder(URI.create(url)).GET().build(),HttpResponse.BodyHandlers.ofByteArray()).body());
        data(request("GET",path(app)+"/resume",null,candidate),200);
        var event=mapper.readTree(jdbc.queryForObject("SELECT payload::text FROM application.outbox",String.class));
        assertEquals("application.created",event.path("event_type").asText());
        assertEquals("submitted",event.path("payload").path("status").asText());
        assertEquals("1.0",event.path("event_version").asText()); UUID.fromString(event.path("event_id").asText());
    }
    @Test void recruiterReadsCapturedDetailsWithoutCallingCurrentProfile() throws Exception {
        var app = submit();
        var captured = app.path("applicantSnapshot");
        assertEquals("https://res.cloudinary.com/test-cloud/image/upload/avatar.jpg", captured.path("avatarUrl").asText());
        assertEquals("University", captured.path("educations").get(0).path("school").asText());
        assertEquals("Developer", captured.path("experiences").get(0).path("title").asText());
        assertEquals("Java Certificate", captured.path("certificates").get(0).path("name").asText());
        emptyDetails=true; detailsFailure=503;
        var detail = data(request("GET",path(app),null,recruiter),200);
        assertEquals(captured, detail.path("applicantSnapshot"));
        var listed = data(request("GET", "/api/v1/recruiter/jobs/" + JOB + "/applications", null, recruiter), 200);
        assertEquals(captured, listed.path("items").get(0).path("applicantSnapshot"));
        error(request("GET",path(app),null,otherRecruiter),404,"APPLICATION_NOT_FOUND");
    }
    @Test void candidatesWithoutDetailsCanStillApply() throws Exception {
        emptyDetails=true;
        var snapshot = submit().path("applicantSnapshot");
        for (String section : List.of("educations", "experiences", "certificates")) {
            assertTrue(snapshot.path(section).isArray());
            assertEquals(0, snapshot.path(section).size());
        }
    }
    @Test void unavailableDetailsDoNotPersistOrCopyResume() throws Exception {
        detailsFailure=503;
        error(request("POST","/api/v1/applications",submitBody(),candidate),503,"DEPENDENCY_UNAVAILABLE");
        assertEquals(0,count("applications")); assertEquals(0,count("outbox")); assertEquals(0,snapshots());
    }
    @Test void legacyDetailsAreEmptyWithoutChangingStoredSnapshot() throws Exception {
        var app=submit();
        jdbc.update("UPDATE application.applications SET applicant_snapshot = applicant_snapshot - 'avatarUrl' - 'educations' - 'experiences' - 'certificates'");
        var before=jdbc.queryForMap("SELECT applicant_snapshot::text,version,updated_at FROM application.applications");
        detailsFailure=503;
        var snapshot=data(request("GET",path(app),null,recruiter),200).path("applicantSnapshot");
        assertTrue(snapshot.has("avatarUrl"));
        assertTrue(snapshot.path("avatarUrl").isNull());
        for (String section : List.of("educations", "experiences", "certificates")) {
            assertTrue(snapshot.path(section).isArray());
            assertEquals(0,snapshot.path(section).size());
        }
        assertEquals(before,jdbc.queryForMap("SELECT applicant_snapshot::text,version,updated_at FROM application.applications"));
    }
    @Test void duplicateIsStableEvenIfJobLaterCloses() throws Exception {
        submit(); accepting=false;
        error(request("POST","/api/v1/applications",submitBody(),candidate),409,"ALREADY_APPLIED");
        assertEquals(1,snapshots()); assertEquals(1,count("applications"));
    }
    @Test void parallelSubmissionsHaveOneWinnerAndOneSnapshot() throws Exception {
        try(var pool=Executors.newFixedThreadPool(6)) {
            var futures=new ArrayList<Future<HttpResponse<String>>>();
            for(int i=0;i<6;i++) futures.add(pool.submit(()->request("POST","/api/v1/applications",submitBody(),candidate)));
            int successes=0;
            for(var future:futures) { var response=future.get(30,TimeUnit.SECONDS); if(response.statusCode()==201) successes++; else error(response,409,"ALREADY_APPLIED"); }
            assertEquals(1,successes);
        }
        assertEquals(1,count("applications")); assertEquals(1,count("status_history")); assertEquals(1,count("outbox")); assertEquals(1,snapshots());
    }
    @Test void closedAndUnknownJobsDoNotPersist() throws Exception {
        accepting=false; error(request("POST","/api/v1/applications",submitBody(),candidate),400,"JOB_CLOSED");
        accepting=true; error(request("POST","/api/v1/applications",submitBody().replace(JOB.toString(),UUID.randomUUID().toString()),candidate),404,"JOB_NOT_FOUND");
        assertEquals(0,count("applications")); assertEquals(0,snapshots());
    }
    @Test void ownershipOfCvIsEnforced() throws Exception {
        error(request("POST","/api/v1/applications",submitBody(),otherCandidate),404,"CV_NOT_FOUND");
        wrongResumeOwner=true; error(request("POST","/api/v1/applications",submitBody(),candidate),503,"DEPENDENCY_UNAVAILABLE");
        assertEquals(0,count("applications"));
    }
    @Test void incompleteProfileAndChangedFileAreRejected() throws Exception {
        profileIncomplete=true; error(request("POST","/api/v1/applications",submitBody(),candidate),400,"PROFILE_INCOMPLETE");
        profileIncomplete=false; sourceMetadataMismatch=true;
        error(request("POST","/api/v1/applications",submitBody(),candidate),503,"DEPENDENCY_UNAVAILABLE"); assertEquals(0,snapshots());
    }
    @Test void remoteFailuresNeverCommitApplication() throws Exception {
        jobFailure=Status.UNAVAILABLE.getCode().value(); error(request("POST","/api/v1/applications",submitBody(),candidate),503,"DEPENDENCY_UNAVAILABLE");
        jobFailure=0; remoteFailure=503; error(request("POST","/api/v1/applications",submitBody(),candidate),503,"DEPENDENCY_UNAVAILABLE");
        remoteFailure=0; OBJECTS.remove(SOURCE); error(request("POST","/api/v1/applications",submitBody(),candidate),503,"DEPENDENCY_UNAVAILABLE");
        assertEquals(0,count("applications")); assertEquals(0,count("outbox"));
    }
    @Test void secondJobCheckCompensatesCopiedFile() throws Exception {
        closeAfterCopy=true; error(request("POST","/api/v1/applications",submitBody(),candidate),400,"JOB_CLOSED");
        assertEquals(2,STATUS_CALLS.get()); assertEquals(0,snapshots()); assertEquals(0,count("applications"));
    }
    @Test void outboxFailureRollsBackApplicationHistoryAndFile() throws Exception {
        jdbc.execute("ALTER TABLE application.outbox ADD CONSTRAINT qa_fail_event CHECK (false) NOT VALID");
        assertEquals(409,request("POST","/api/v1/applications",submitBody(),candidate).statusCode());
        assertEquals(0,count("applications")); assertEquals(0,count("status_history")); assertEquals(0,count("outbox")); assertEquals(0,snapshots());
    }
    @Test void candidateAndRecruiterListsAreIsolated() throws Exception {
        var app=submit();
        assertEquals(1,data(request("GET","/api/v1/applications",null,candidate),200).path("totalElements").asInt());
        assertEquals(0,data(request("GET","/api/v1/applications",null,otherCandidate),200).path("totalElements").asInt());
        assertEquals(1,data(request("GET","/api/v1/recruiter/jobs/"+JOB+"/applications",null,recruiter),200).path("totalElements").asInt());
        error(request("GET","/api/v1/recruiter/jobs/"+JOB+"/applications",null,otherRecruiter),404,"JOB_NOT_FOUND");
        for(String suffix:List.of("","/history","/resume")) {
            error(request("GET",path(app)+suffix,null,otherCandidate),404,"APPLICATION_NOT_FOUND");
            error(request("GET",path(app)+suffix,null,otherRecruiter),404,"APPLICATION_NOT_FOUND");
        }
    }
    @Test void recruiterCanReadEmptyOwnedJob() throws Exception {
        assertEquals(0,data(request("GET","/api/v1/recruiter/jobs/"+JOB+"/applications",null,recruiter),200).path("totalElements").asInt());
        error(request("GET","/api/v1/recruiter/jobs/"+JOB+"/applications",null,otherRecruiter),404,"JOB_NOT_FOUND");
    }
    @Test void recruiterStateMachineAndHistoryAreVersioned() throws Exception {
        var app=submit(); long version=0;
        for(String next:List.of("reviewing","shortlisted","interview_scheduled","offered","hired")) {
            app=data(request("PATCH",path(app)+"/status",updateBody(next,version++),recruiter),200);
            assertEquals(next,app.path("status").asText()); assertEquals(version,app.path("version").asLong());
        }
        assertEquals(6,data(request("GET",path(app)+"/history",null,candidate),200).size());
        assertEquals(6,count("outbox"));
        error(request("POST",path(app)+"/withdraw","{\"version\":5}",candidate),409,"INVALID_TRANSITION");
    }
    @Test void staleAndIllegalChangesDoNotCreateAudit() throws Exception {
        var app=submit();
        error(request("PATCH",path(app)+"/status",updateBody("hired",0),recruiter),409,"INVALID_TRANSITION");
        error(request("PATCH",path(app)+"/status",updateBody("reviewing",9),recruiter),409,"STALE_VERSION");
        error(request("PATCH",path(app)+"/status",updateBody("reviewing",0),otherRecruiter),404,"APPLICATION_NOT_FOUND");
        assertEquals(1,count("status_history")); assertEquals(1,count("outbox"));
    }
    @Test void withdrawalIsIdempotentAndPreventsReapplication() throws Exception {
        var app=submit(); String body="{\"version\":0,\"reason\":\"Changed plans\"}";
        error(request("POST",path(app)+"/withdraw",body,otherCandidate),404,"APPLICATION_NOT_FOUND");
        assertEquals("withdrawn",data(request("POST",path(app)+"/withdraw",body,candidate),200).path("status").asText());
        data(request("POST",path(app)+"/withdraw",body,candidate),200); assertEquals(2,count("status_history")); assertEquals(2,count("outbox"));
        error(request("POST","/api/v1/applications",submitBody(),candidate),409,"ALREADY_APPLIED");
        error(request("PATCH",path(app)+"/status",updateBody("reviewing",1),recruiter),409,"INVALID_TRANSITION");
    }
    @Test void parallelStatusUpdatesUseOptimisticLock() throws Exception {
        var app=submit();
        try(var pool=Executors.newFixedThreadPool(2)) {
            var a=pool.submit(()->request("PATCH",path(app)+"/status",updateBody("reviewing",0),recruiter));
            var b=pool.submit(()->request("PATCH",path(app)+"/status",updateBody("rejected",0),recruiter));
            var codes=new ArrayList<>(List.of(a.get().statusCode(),b.get().statusCode())); Collections.sort(codes);
            assertEquals(List.of(200,409),codes);
        }
        assertEquals(2,count("outbox")); assertEquals(2,count("status_history"));
    }
    @Test void authenticationRolesPermissionsAndRefreshTokensAreChecked() throws Exception {
        assertEquals(401,request("POST","/api/v1/applications",submitBody(),null).statusCode());
        assertEquals(401,request("POST","/api/v1/applications",submitBody(),"invalid").statusCode());
        String refresh=Jwts.builder().subject(USER.toString()).expiration(Date.from(Instant.now().plusSeconds(300)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
        error(request("POST","/api/v1/applications",submitBody(),refresh),401,"INVALID_TOKEN");
        assertEquals(403,request("POST","/api/v1/applications",submitBody(),recruiter).statusCode());
        assertEquals(403,request("POST","/api/v1/applications",submitBody(),token(USER,"CANDIDATE",List.of("application:read"))).statusCode());
    }
    @Test void bodyAndPaginationValidationUseStandardErrors() throws Exception {
        error(request("POST","/api/v1/applications","{}",candidate),400,"VALIDATION_FAILED");
        error(request("POST","/api/v1/applications","{",candidate),400,"VALIDATION_FAILED");
        for(String query:List.of("size=0","size=101","page=-1","page=10001","status=bogus"))
            error(request("GET","/api/v1/applications?"+query,null,candidate),400,"VALIDATION_FAILED");
        var app=submit();
        error(request("PATCH",path(app)+"/status","{\"status\":\"reviewing\"}",recruiter),400,"VALIDATION_FAILED");
        error(request("POST",path(app)+"/withdraw","{\"version\":-1}",candidate),400,"VALIDATION_FAILED");
    }
    @Test void readsDoNotMutateAndFiltersAreStable() throws Exception {
        var app=submit(); var before=jdbc.queryForMap("SELECT version,updated_at FROM application.applications");
        data(request("GET",path(app),null,candidate),200); data(request("GET",path(app)+"/history",null,recruiter),200);
        assertEquals(1,data(request("GET","/api/v1/applications?status=submitted&size=1",null,candidate),200).path("items").size());
        assertEquals(0,data(request("GET","/api/v1/applications?status=rejected",null,candidate),200).path("totalElements").asInt());
        assertEquals(before,jdbc.queryForMap("SELECT version,updated_at FROM application.applications")); assertEquals(1,count("outbox"));
    }
    @Test void livenessAndReadinessReflectStorageOutage() throws Exception {
        assertEquals(200,request("GET","/health",null,null).statusCode()); assertEquals(200,request("GET","/ready",null,null).statusCode());
        storageFailure=true; assertEquals(503,request("GET","/ready",null,null).statusCode());
        assertEquals(200,request("GET","/health",null,null).statusCode());
    }
}
