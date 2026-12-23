package com.searchjob.jobpostingservice;

import com.searchjob.jobpostingservice.infrastructure.client.CompanyClient;
import com.searchjob.jobpostingservice.infrastructure.scheduler.JobMaintenance;
import com.searchjob.jobpostingservice.infrastructure.persistence.CompanyVisibilityService;
import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.*;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

// Exercise REST binding and database filters independently of the deferred search-cache changes.
@org.springframework.test.context.TestPropertySource(properties = {"jobs.cqrs.read-store=postgres", "jobs.cqrs.consumer-enabled=false"})
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"jobs.grpc.enabled=false", "spring.cache.type=none"})
class JobRestApiIntegrationTests {
    static final String SECRET = "rest-api-test-signing-key-with-at-least-32-bytes!";
    static final UUID COMPANY_A = UUID.fromString("a1000000-0000-0000-0000-000000000001");
    static final UUID COMPANY_B = UUID.fromString("a1000000-0000-0000-0000-000000000002");
    static final UUID USER_A = UUID.fromString("a2000000-0000-0000-0000-000000000001");
    static final UUID USER_B = UUID.fromString("a2000000-0000-0000-0000-000000000002");
    static final MutableClock TEST_CLOCK = new MutableClock();
    static final Map<UUID, String> verification = new ConcurrentHashMap<>();
    static final Map<Long, String> industries = new ConcurrentHashMap<>();
    static volatile int companyHttpStatus = 200;
    static final AtomicInteger publicCompanyCalls = new AtomicInteger();
    static final HttpServer companyServer;
    static final HttpClient HTTP = HttpClient.newHttpClient();
    static {
        try {
            companyServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            companyServer.createContext("/api/v1/", exchange -> {
                String industryPath = exchange.getRequestURI().getPath();
                if (industryPath.startsWith("/api/v1/industries")) {
                    String body;
                    int status = companyHttpStatus;
                    if (industryPath.equals("/api/v1/industries")) {
                        body = "{\"data\":[" + industries.entrySet().stream()
                                .map(i -> "{\"id\":" + i.getKey() + ",\"name\":\"" + i.getValue() + "\"}")
                                .collect(java.util.stream.Collectors.joining(",")) + "]}";
                    } else {
                        long id = Long.parseLong(industryPath.substring(industryPath.lastIndexOf('/') + 1));
                        if (!industries.containsKey(id)) status = 404;
                        body = "{\"data\":{\"id\":" + id + ",\"name\":\"" + industries.get(id) + "\"}}";
                    }
                    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(status, bytes.length);
                    try (var output = exchange.getResponseBody()) { output.write(bytes); }
                    return;
                }
                UUID company;
                if (exchange.getRequestURI().getPath().equals("/api/v1/recruiter/company")) {
                    var claims = Jwts.parser().verifyWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).build()
                            .parseSignedClaims(exchange.getRequestHeaders().getFirst("Authorization").substring(7)).getPayload();
                    company = USER_B.toString().equals(claims.getSubject()) ? COMPANY_B : COMPANY_A;
                } else {
                    publicCompanyCalls.incrementAndGet();
                    String path = exchange.getRequestURI().getPath();
                    company = UUID.fromString(path.substring(path.lastIndexOf('/') + 1));
                }
                String body = "{\"code\":200,\"data\":{\"id\":\"" + company + "\",\"name\":\"Company\",\"verificationStatus\":\"" + verification.getOrDefault(company, "VERIFIED") + "\"}}";
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(companyHttpStatus, bytes.length);
                try (var output = exchange.getResponseBody()) { output.write(bytes); }
            });
            companyServer.start();
        } catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }
    static class MutableClock extends Clock {
        volatile Instant now = Instant.now();
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return this; }
        public Instant instant() { return now; }
        void advance(long seconds) { now = now.plusSeconds(seconds); }
    }
    @TestConfiguration(proxyBeanMethods = false)
    static class TimeOverride {
        @Bean @Primary Clock testClock() { return TEST_CLOCK; }
        @Bean org.springframework.cache.CacheManager testCacheManager() {
            return new org.springframework.cache.support.NoOpCacheManager();
        }
    }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        registry.add("jwt.secret", () -> SECRET);
        registry.add("clients.company.base-url", () -> "http://127.0.0.1:" + companyServer.getAddress().getPort());
        registry.add("jobs.scheduling-enabled", () -> false);
    }
    @Value("${local.server.port}") int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper mapper;
    @Autowired CompanyClient companyClient;
    @Autowired CompanyVisibilityService visibility;
    @MockitoBean com.searchjob.jobpostingservice.application.port.JobPostingQuotaPort postingQuota;
    @Autowired com.searchjob.jobpostingservice.application.usecase.JobEligibilityUseCase eligibility;
    @Autowired com.searchjob.jobpostingservice.infrastructure.messaging.IndustryEventConsumer industryEvents;
    Long category;
    List<Long> skillIds;
    String recruiterA, recruiterB, candidateA, candidateB;

    @BeforeEach void setup() {
        TEST_CLOCK.now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        verification.clear(); industries.clear(); companyHttpStatus = 200; publicCompanyCalls.set(0);
        jdbc.update("DELETE FROM jobs.job_moderation_logs WHERE job_post_id IN (SELECT job_post_id FROM jobs.job_posts WHERE company_id IN (?,?))", COMPANY_A, COMPANY_B);
        jdbc.update("DELETE FROM jobs.job_posts WHERE company_id IN (?,?)", COMPANY_A, COMPANY_B);
        jdbc.update("DELETE FROM jobs.company_visibility WHERE company_id IN (?,?)", COMPANY_A, COMPANY_B);
        category = jdbc.queryForObject("SELECT min(category_id) FROM jobs.job_categories", Long.class);
        skillIds = jdbc.queryForList("SELECT skill_id FROM jobs.skills ORDER BY skill_id LIMIT 3", Long.class);
        recruiterA = token(USER_A, "RECRUITER", List.of("job_post:*"));
        recruiterB = token(USER_B, "RECRUITER", List.of("job_post:*"));
        candidateA = token(USER_A, "CANDIDATE", List.of());
        candidateB = token(USER_B, "CANDIDATE", List.of());
    }
    @AfterAll static void stopStub() { companyServer.stop(0); }
    String token(UUID user, String role, List<String> permissions) {
        return Jwts.builder().subject(user.toString()).claim("roles", List.of(role)).claim("permissions", permissions)
                .expiration(Date.from(Instant.now().plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
    }
    HttpResponse<String> request(String method, String path, String body, String token) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(15));
        if (token != null) builder.header("Authorization", "Bearer " + token);
        if (body != null) builder.header("Content-Type", "application/json");
        return HTTP.send(builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }
    JsonNode data(HttpResponse<String> response, int code) throws Exception {
        assertEquals(code, response.statusCode(), response.body());
        return mapper.readTree(response.body()).path("data");
    }
    String fullBody(String title, boolean negotiable) {
        return """
                {"title":"%s","description":"Build backend systems","requirements":"Java and SQL",
                "categoryId":%d,"skillIds":[%d,%d],"salaryMin":100,"salaryMax":300,"salaryCurrency":"VND",
                "isSalaryNegotiable":%s,"location":"Da Nang","experienceLevel":"JUNIOR","jobType":"FULL_TIME",
                "workMode":"HYBRID","headCount":2,"deadline":"%s"}
                """.formatted(title, category, skillIds.get(0), skillIds.get(1), negotiable, Instant.now().plusSeconds(86400));
    }
    JsonNode create(String body) throws Exception { return data(request("POST", "/api/v1/recruiter/jobs", body, recruiterA), 201); }
    JsonNode command(JsonNode job, String command) throws Exception {
        return data(request("POST", "/api/v1/recruiter/jobs/" + job.path("jobPostId").asText() + "/" + command,
                "{\"version\":" + job.path("version").asLong() + ",\"reason\":\"test close\"}", recruiterA), 200);
    }
    JsonNode published(String title, boolean negotiable) throws Exception {
        return command(create(fullBody(title, negotiable)), "publish");
    }
    String jobPath(JsonNode job) { return "/api/v1/recruiter/jobs/" + job.path("jobPostId").asText(); }
    String publicPath(JsonNode job) { return "/api/v1/jobs/" + job.path("jobPostId").asText(); }
    JobMaintenance maintenance() { return new JobMaintenance(new com.searchjob.jobpostingservice.application.service.JobMaintenanceService(
            new com.searchjob.jobpostingservice.infrastructure.persistence.adapter.JobMaintenancePersistenceAdapter(jdbc), companyClient, visibility, TEST_CLOCK)); }

    String structuredBody(String title, String addresses) {
        return fullBody(title, false).replace("\"location\":\"Da Nang\"", "\"locations\":" + addresses);
    }

    @Test void adminManagesPositionsWithOptionalIndustryAndSelectionState() throws Exception {
        String admin = token(USER_A, "ADMIN", List.of());
        String base = "/api/v1/admin/job-categories";
        String name = "Position-" + UUID.randomUUID();
        var created = data(request("POST", base, "{\"categoryName\":\"  " + name + "  \"}", admin), 201);
        long id = created.path("categoryId").asLong();
        String path = base + "/" + id;
        assertEquals(name, created.path("categoryName").asText());
        assertTrue(created.path("isActive").asBoolean());
        assertTrue(created.path("industryId").isNull());
        long industry = ThreadLocalRandom.current().nextLong(1000000, Long.MAX_VALUE);
        industries.put(industry, "Information Technology");
        var linked = data(request("PUT", path, mapper.writeValueAsString(Map.of(
                "categoryName", name, "industryId", industry, "isActive", false)), admin), 200);
        assertEquals(industry, linked.path("industryId").asLong());
        assertEquals("Information Technology", linked.path("industryName").asText());
        assertFalse(linked.path("isActive").asBoolean());
        assertEquals(1, data(request("GET", base + "?industryId=" + industry + "&isActive=false&q=" + name,
                null, admin), 200).path("totalElements").asLong());
        assertEquals("Information Technology", data(request("GET", path, null, admin), 200).path("industryName").asText());
        var catalog = data(request("GET", "/api/v1/job-categories", null, null), 200);
        assertFalse(java.util.stream.StreamSupport.stream(catalog.spliterator(), false)
                .anyMatch(c -> c.path("categoryId").asLong() == id));
        var noParent = data(request("PUT", path,
                "{\"categoryName\":\"" + name + "\",\"industryId\":null,\"isActive\":true}", admin), 200);
        assertTrue(noParent.path("industryId").isNull());
        assertTrue(noParent.path("industryName").isNull());
        assertEquals(204, request("DELETE", path, null, admin).statusCode());
        assertEquals(404, request("GET", path, null, admin).statusCode());
        assertEquals(404, request("PUT", path, "{\"categoryName\":\"Missing\"}", admin).statusCode());
        assertEquals(404, request("DELETE", path, null, admin).statusCode());
    }

    @Test void positionCrudEnforcesAdminValidationDuplicatesAndUsedCategory() throws Exception {
        String admin = token(USER_A, "ADMIN", List.of());
        String base = "/api/v1/admin/job-categories";
        String path = base + "/" + category;
        for (String method : List.of("GET", "POST", "PUT", "DELETE")) {
            String target = method.equals("POST") ? base : path;
            String body = method.equals("POST") || method.equals("PUT") ? "{\"categoryName\":\"Valid\"}" : null;
            assertEquals(401, request(method, target, body, null).statusCode());
            assertEquals(403, request(method, target, body, recruiterA).statusCode());
            assertEquals(403, request(method, target, body, candidateA).statusCode());
        }
        assertEquals(403, request("GET", base, null, recruiterA).statusCode());
        for (String body : List.of("{}", "{\"categoryName\":\"  \"}",
                "{\"categoryName\":\"" + "x".repeat(101) + "\"}",
                "{\"categoryName\":\"Valid\",\"industryId\":0}",
                "{\"categoryName\":\"Valid\",\"industryId\":999999}")) {
            assertEquals(400, request("POST", base, body, admin).statusCode(), body);
            assertEquals(400, request("PUT", path, body, admin).statusCode(), body);
        }
        for (String query : List.of("size=0", "size=101", "page=-1", "industryId=-1", "isActive=invalid")) {
            assertEquals(400, request("GET", base + "?" + query, null, admin).statusCode());
        }
        for (String invalidId : List.of("0", "-1", "abc")) {
            assertEquals(400, request("GET", base + "/" + invalidId, null, admin).statusCode());
        }
        String name = "Position-" + UUID.randomUUID();
        var created = data(request("POST", base, "{\"categoryName\":\"" + name + "\"}", admin), 201);
        String createdPath = base + "/" + created.path("categoryId").asLong();
        assertEquals(409, request("POST", base, "{\"categoryName\":\" " + name.toUpperCase(Locale.ROOT) + " \"}", admin).statusCode());
        String seedName = jdbc.queryForObject("SELECT category_name FROM jobs.job_categories WHERE category_id=?", String.class, category);
        assertEquals(409, request("PUT", createdPath, mapper.writeValueAsString(Map.of("categoryName", seedName)), admin).statusCode());
        create(fullBody("Keep referenced category", false));
        var blocked = request("DELETE", path, null, admin);
        assertEquals(409, blocked.statusCode());
        assertEquals("CATEGORY_IN_USE", mapper.readTree(blocked.body()).path("error").path("code").asText());
        assertEquals(204, request("DELETE", createdPath, null, admin).statusCode());
    }

    @Test void disabledPositionCanBeRetainedButCannotBeNewlySelected() throws Exception {
        String admin = token(USER_A, "ADMIN", List.of());
        String base = "/api/v1/admin/job-categories";
        String name = "Disabled-" + UUID.randomUUID();
        long id = data(request("POST", base, "{\"categoryName\":\"" + name + "\"}", admin), 201).path("categoryId").asLong();
        String body = fullBody("Old selection", false).replace("\"categoryId\":" + category, "\"categoryId\":" + id);
        var job = command(create(body), "publish");
        data(request("PUT", base + "/" + id, "{\"categoryName\":\"" + name + "\",\"isActive\":false}", admin), 200);
        assertEquals(400, request("POST", "/api/v1/recruiter/jobs", body, recruiterA).statusCode());
        var updateBody = (tools.jackson.databind.node.ObjectNode) mapper.readTree(body);
        updateBody.put("version", job.path("version").asLong());
        String update = mapper.writeValueAsString(updateBody);
        data(request("PUT", "/api/v1/recruiter/jobs/" + job.path("jobPostId").asText(), update, recruiterA), 200);
        data(request("GET", publicPath(job), null, null), 200);
    }

    @Test void industryDeletionDetachesPositionsAndPreventsStaleReassignment() throws Exception {
        String admin = token(USER_A, "ADMIN", List.of());
        String base = "/api/v1/admin/job-categories";
        long industry = ThreadLocalRandom.current().nextLong(1000000, Long.MAX_VALUE);
        industries.put(industry, "Technology");
        String body = mapper.writeValueAsString(Map.of("categoryName", "Linked-" + UUID.randomUUID(), "industryId", industry));
        long id = data(request("POST", base, body, admin), 201).path("categoryId").asLong();
        industries.remove(industry);
        var pending = data(request("GET", base + "/" + id, null, admin), 200);
        assertTrue(pending.path("industryName").isNull());
        String event = "{\"event_type\":\"company.industry_deleted\",\"payload\":{\"industry_id\":" + industry + "}}";
        industryEvents.consume(event);
        industryEvents.consume(event); // Kafka redelivery is harmless.
        assertTrue(data(request("GET", base + "/" + id, null, admin), 200).path("industryId").isNull());
        industries.put(industry, "Stale company response");
        assertEquals(400, request("PUT", base + "/" + id, body, admin).statusCode());
        assertEquals(204, request("DELETE", base + "/" + id, null, admin).statusCode());
    }

    @Test void industryLookupFailureDoesNotPreventCreatingUnparentedPositions() throws Exception {
        String admin = token(USER_A, "ADMIN", List.of());
        companyHttpStatus = 503;
        String base = "/api/v1/admin/job-categories";
        String name = "NoParent-" + UUID.randomUUID();
        var result = data(request("POST", base, "{\"categoryName\":\"" + name + "\"}", admin), 201);
        industries.put(999999L, "Unavailable");
        assertEquals(503, request("POST", base, "{\"categoryName\":\"Another\",\"industryId\":999999}", admin).statusCode());
        assertEquals(204, request("DELETE", base + "/" + result.path("categoryId").asLong(), null, admin).statusCode());
    }

    @Test void adminCanManageSkillsAndPublicCanReadThem() throws Exception {
        String admin = token(USER_A, "ADMIN", List.of());
        String name = "Skill QA " + UUID.randomUUID();
        var created = request("POST", "/api/v1/skills", "{\"skillName\":\"  " + name + "  \"}", admin);
        var skill = data(created, 201);
        String path = "/api/v1/skills/" + skill.path("skillId").asLong();
        assertEquals(path, created.headers().firstValue("Location").orElseThrow());
        assertEquals(name, skill.path("skillName").asText());
        assertEquals(name, data(request("GET", path, null, null), 200).path("skillName").asText());
        assertEquals(1, data(request("GET", "/api/v1/skills?q=" + URLEncoder.encode(name, StandardCharsets.UTF_8), null, null), 200)
                .path("totalElements").asLong());
        assertEquals(name + " renamed", data(request("PUT", path,
                "{\"skillName\":\"" + name + " renamed\"}", admin), 200).path("skillName").asText());
        assertEquals(200, request("PUT", path, "{\"skillName\":\"" + name + " renamed\"}", admin).statusCode());
        var deleted = request("DELETE", path, null, admin);
        assertEquals(204, deleted.statusCode());
        assertEquals("", deleted.body());
        assertEquals(404, request("GET", path, null, null).statusCode());
        assertEquals(404, request("PUT", path, "{\"skillName\":\"Missing\"}", admin).statusCode());
        assertEquals(404, request("DELETE", path, null, admin).statusCode());
    }

    @Test void skillWritesRequireAdminAndValidateNamesAndIds() throws Exception {
        String admin = token(USER_A, "ADMIN", List.of());
        String path = "/api/v1/skills/" + skillIds.get(0);
        for (String method : List.of("POST", "PUT", "DELETE")) {
            String target = method.equals("POST") ? "/api/v1/skills" : path;
            String body = method.equals("DELETE") ? null : "{\"skillName\":\"Forbidden\"}";
            assertEquals(401, request(method, target, body, null).statusCode());
            assertEquals(403, request(method, target, body, candidateA).statusCode());
            assertEquals(403, request(method, target, body, recruiterA).statusCode());
        }
        for (String body : List.of("{}", "{\"skillName\":null}", "{\"skillName\":\"  \"}",
                "{\"skillName\":\"" + "x".repeat(101) + "\"}", "{")) {
            assertEquals(400, request("POST", "/api/v1/skills", body, admin).statusCode(), body);
            assertEquals(400, request("PUT", path, body, admin).statusCode(), body);
        }
        for (String id : List.of("0", "-1", "abc")) {
            assertEquals(400, request("GET", "/api/v1/skills/" + id, null, null).statusCode());
            assertEquals(400, request("PUT", "/api/v1/skills/" + id, "{\"skillName\":\"Valid\"}", admin).statusCode());
            assertEquals(400, request("DELETE", "/api/v1/skills/" + id, null, admin).statusCode());
        }
    }

    @Test void duplicateSkillsAreRejectedAndReferencedSkillsCannotBeDeleted() throws Exception {
        String admin = token(USER_A, "ADMIN", List.of());
        String name = "Skill QA " + UUID.randomUUID();
        var first = data(request("POST", "/api/v1/skills", "{\"skillName\":\"" + name + "\"}", admin), 201);
        String path = "/api/v1/skills/" + first.path("skillId").asLong();
        assertEquals(409, request("POST", "/api/v1/skills",
                "{\"skillName\":\" " + name.toUpperCase(Locale.ROOT) + " \"}", admin).statusCode());
        String existing = jdbc.queryForObject("SELECT skill_name FROM jobs.skills WHERE skill_id=?", String.class, skillIds.get(0));
        assertEquals(409, request("PUT", path, mapper.writeValueAsString(Map.of("skillName", existing)), admin).statusCode());
        var job = create("{\"skillIds\":[" + first.path("skillId").asLong() + "]}");
        var blocked = request("DELETE", path, null, admin);
        assertEquals(409, blocked.statusCode());
        assertEquals("SKILL_IN_USE", mapper.readTree(blocked.body()).path("error").path("code").asText());
        assertEquals(first.path("skillId").asLong(), data(request("GET", jobPath(job), null, recruiterA), 200)
                .path("skillIds").get(0).asLong());
        assertEquals(name + " renamed", data(request("PUT", path,
                "{\"skillName\":\"" + name + " renamed\"}", admin), 200).path("skillName").asText());
        assertEquals(first.path("skillId").asLong(), data(request("GET", jobPath(job), null, recruiterA), 200)
                .path("skillIds").get(0).asLong());
    }

    @Test void concurrentSkillCreationCannotCreateDuplicateNames() throws Exception {
        String admin = token(USER_A, "ADMIN", List.of());
        String name = "Skill QA " + UUID.randomUUID();
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> {
                start.await();
                return request("POST", "/api/v1/skills", "{\"skillName\":\"" + name + "\"}", admin).statusCode();
            });
            var second = pool.submit(() -> {
                start.await();
                return request("POST", "/api/v1/skills", "{\"skillName\":\" " + name.toUpperCase(Locale.ROOT) + " \"}", admin).statusCode();
            });
            start.countDown();
            assertEquals(List.of(201, 409), java.util.stream.Stream.of(first.get(), second.get()).sorted().toList());
        }
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM jobs.skills WHERE lower(btrim(skill_name))=lower(?)", Integer.class, name));
    }

    @Test void catalogsAndStructuredLocationsSupportExactFiltersWithoutDuplicateJobs() throws Exception {
        var provinces = data(request("GET", "/api/v1/job-locations", null, null), 200);
        assertEquals(34, provinces.size());
        long province = provinces.get(0).path("id").asLong();
        var wards = data(request("GET", "/api/v1/job-locations?parentId=" + province, null, null), 200);
        assertTrue(wards.size() >= 2);
        for (var item : provinces) assertEquals("PROVINCE", item.path("type").asText());
        for (var item : wards) {
            assertEquals("WARD", item.path("type").asText());
            assertEquals(province, item.path("parentId").asLong());
        }
        assertEquals(0, data(request("GET", "/api/v1/job-locations?parentId=" + wards.get(0).path("id").asLong(), null, null), 200).size());
        long ward1 = wards.get(0).path("id").asLong(), ward2 = wards.get(1).path("id").asLong();
        String addresses = "[{\"provinceId\":%d,\"wardId\":%d,\"addressLine\":\"123 Test\"},{\"provinceId\":%d,\"wardId\":%d}]"
                .formatted(province, ward1, province, ward2);
        var job = command(create(structuredBody("Structured", addresses)), "publish");
        assertEquals(2, job.path("locations").size());
        assertFalse(job.path("locations").get(0).has("districtId"));
        assertEquals(province, job.path("locations").get(0).path("provinceId").asLong());
        assertEquals(ward1, job.path("locations").get(0).path("wardId").asLong());
        assertTrue(job.path("location").asText().contains(wards.get(0).path("name").asText()));
        assertEquals(2, data(request("GET", publicPath(job), null, null), 200).path("locations").size());
        String base = "/api/v1/jobs?companyId=" + COMPANY_A;
        var page = data(request("GET", base + "&provinceId=" + province + "&size=1", null, null), 200);
        assertEquals(1, page.path("totalElements").asLong());
        assertEquals(2, page.path("items").get(0).path("locations").size());
        assertEquals(1, data(request("GET", base + "&wardId=" + ward2, null, null), 200).path("totalElements").asLong());
        long otherProvince = provinces.get(1).path("id").asLong();
        long otherWard = data(request("GET", "/api/v1/job-locations?parentId=" + otherProvince, null, null), 200).get(0).path("id").asLong();
        var multi = command(create(structuredBody("Two cities", "[{\"provinceId\":%d,\"wardId\":%d},{\"provinceId\":%d,\"wardId\":%d}]"
                .formatted(province, ward1, otherProvince, otherWard))), "publish");
        assertEquals(0, data(request("GET", base + "&provinceId=" + province + "&wardId=" + otherWard, null, null), 200).path("totalElements").asLong());
        assertEquals(1, data(request("GET", base + "&provinceId=" + otherProvince + "&wardId=" + otherWard, null, null), 200).path("totalElements").asLong());
        assertEquals(2, data(request("GET", "/api/v1/recruiter/jobs?provinceId=" + province, null, recruiterA), 200).path("totalElements").asLong());
        assertEquals(200, request("POST", "/api/v1/saved-jobs", "{\"jobPostId\":\"" + multi.path("jobPostId").asText() + "\"}", candidateA).statusCode());
        assertEquals(200, request("GET", "/api/v1/saved-jobs", null, candidateA).statusCode());
    }
    @Test void filtersMultipleProvincesWithOrAndKeepsPaginationUnique() throws Exception {
        var provinces = data(request("GET", "/api/v1/job-locations", null, null), 200);
        long first = provinces.get(0).path("id").asLong();
        long second = provinces.get(1).path("id").asLong();
        long outside = provinces.get(2).path("id").asLong();
        long secondWard = data(request("GET", "/api/v1/job-locations?parentId=" + second, null, null), 200)
                .get(0).path("id").asLong();
        var firstJob = command(create(structuredBody("First city", "[{\"provinceId\":" + first + "}]")), "publish");
        var secondJob = command(create(structuredBody("Second city", "[{\"provinceId\":" + second + "}]")), "publish");
        var bothJob = command(create(structuredBody("Both cities", "[{\"provinceId\":%d},{\"provinceId\":%d,\"wardId\":%d}]"
                .formatted(first, second, secondWard))), "publish");
        command(create(structuredBody("Outside", "[{\"provinceId\":" + outside + "}]")), "publish");
        published("Legacy location only", false);

        String base = "/api/v1/jobs?companyId=" + COMPANY_A;
        String selected = "&provinceIds=" + first + "&provinceIds=" + second;
        var expected = Set.of(firstJob.path("jobPostId").asText(), secondJob.path("jobPostId").asText(), bothJob.path("jobPostId").asText());
        var actual = new HashSet<String>();
        for (int index = 0; index < 3; index++) {
            var page = data(request("GET", base + selected + "&size=1&page=" + index, null, null), 200);
            assertEquals(3, page.path("totalElements").asLong());
            assertEquals(1, page.path("items").size());
            assertTrue(actual.add(page.path("items").get(0).path("jobPostId").asText()));
        }
        assertEquals(expected, actual);
        assertEquals(3, data(request("GET", base + "&provinceIds=" + first + "," + second, null, null), 200).path("totalElements").asLong());
        assertEquals(3, data(request("GET", base + selected + "&provinceIds=" + first, null, null), 200).path("totalElements").asLong());
        assertEquals(3, data(request("GET", base + "&provinceId=" + first + "&provinceIds=" + second, null, null), 200).path("totalElements").asLong());
        assertEquals(2, data(request("GET", base + "&provinceIds=" + first, null, null), 200).path("totalElements").asLong());
        assertEquals(0, data(request("GET", base + "&provinceIds=999999999", null, null), 200).path("totalElements").asLong());
        assertEquals(5, data(request("GET", base, null, null), 200).path("totalElements").asLong());
        assertEquals(5, data(request("GET", base + "&provinceIds=", null, null), 200).path("totalElements").asLong());
        assertEquals(1, data(request("GET", base + selected + "&wardId=" + secondWard, null, null), 200).path("totalElements").asLong());
        assertEquals(0, data(request("GET", base + "&provinceIds=" + first + "&provinceIds=" + outside + "&wardId=" + secondWard, null, null), 200).path("totalElements").asLong());
        assertEquals(3, data(request("GET", "/api/v1/recruiter/jobs?provinceIds=" + first + "&provinceIds=" + second, null, recruiterA), 200).path("totalElements").asLong());
    }
    @Test void filtersMultipleWardsOnTheSameAddressAndKeepsPaginationUnique() throws Exception {
        var provinces = data(request("GET", "/api/v1/job-locations", null, null), 200);
        long first = provinces.get(0).path("id").asLong(), second = provinces.get(1).path("id").asLong();
        var firstWards = data(request("GET", "/api/v1/job-locations?parentId=" + first, null, null), 200);
        long ward1 = firstWards.get(0).path("id").asLong(), outsideWard = firstWards.get(1).path("id").asLong();
        long ward2 = data(request("GET", "/api/v1/job-locations?parentId=" + second, null, null), 200)
                .get(0).path("id").asLong();
        var firstJob = command(create(structuredBody("First ward", "[{\"provinceId\":%d,\"wardId\":%d}]"
                .formatted(first, ward1))), "publish");
        var secondJob = command(create(structuredBody("Second ward", "[{\"provinceId\":%d,\"wardId\":%d}]"
                .formatted(second, ward2))), "publish");
        var bothJob = command(create(structuredBody("Both wards", "[{\"provinceId\":%d,\"wardId\":%d},{\"provinceId\":%d,\"wardId\":%d}]"
                .formatted(first, ward1, second, ward2))), "publish");
        command(create(structuredBody("Unselected ward", "[{\"provinceId\":%d,\"wardId\":%d}]"
                .formatted(first, outsideWard))), "publish");
        command(create(structuredBody("Province only", "[{\"provinceId\":" + first + "}]")), "publish");
        published("Legacy location only", false);

        String base = "/api/v1/jobs?companyId=" + COMPANY_A;
        String selected = "&wardIds=" + ward1 + "&wardIds=" + ward2;
        var expected = Set.of(firstJob.path("jobPostId").asText(), secondJob.path("jobPostId").asText(), bothJob.path("jobPostId").asText());
        var actual = new HashSet<String>();
        for (int index = 0; index < 3; index++) {
            var page = data(request("GET", base + selected + "&size=1&page=" + index, null, null), 200);
            assertEquals(3, page.path("totalElements").asLong());
            assertEquals(1, page.path("items").size());
            assertTrue(actual.add(page.path("items").get(0).path("jobPostId").asText()));
        }
        assertEquals(expected, actual);
        assertEquals(3, data(request("GET", base + "&wardIds=" + ward1 + "," + ward2, null, null), 200).path("totalElements").asLong());
        assertEquals(3, data(request("GET", base + selected + "&wardIds=" + ward1, null, null), 200).path("totalElements").asLong());
        assertEquals(3, data(request("GET", base + "&wardId=" + ward1 + "&wardIds=" + ward2, null, null), 200).path("totalElements").asLong());
        assertEquals(2, data(request("GET", base + "&wardIds=" + ward1, null, null), 200).path("totalElements").asLong());
        assertEquals(2, data(request("GET", base + "&wardId=" + ward1, null, null), 200).path("totalElements").asLong());
        assertEquals(0, data(request("GET", base + "&wardIds=999999999", null, null), 200).path("totalElements").asLong());
        assertEquals(6, data(request("GET", base, null, null), 200).path("totalElements").asLong());
        assertEquals(6, data(request("GET", base + "&wardIds=", null, null), 200).path("totalElements").asLong());
        assertEquals(3, data(request("GET", base + selected + "&provinceIds=" + first + "&provinceIds=" + second, null, null), 200).path("totalElements").asLong());
        assertEquals(2, data(request("GET", base + selected + "&provinceId=" + first, null, null), 200).path("totalElements").asLong());
        // Both-wards job must not match a province on one address and a ward on another.
        assertEquals(0, data(request("GET", base + "&provinceIds=" + first + "&wardIds=" + ward2, null, null), 200).path("totalElements").asLong());
        assertEquals(3, data(request("GET", "/api/v1/recruiter/jobs?" + selected.substring(1), null, recruiterA), 200).path("totalElements").asLong());
        assertEquals(0, data(request("GET", "/api/v1/recruiter/jobs?provinceIds=" + first + "&wardIds=" + ward2, null, recruiterA), 200).path("totalElements").asLong());
    }
    @Test void validatesLocationTypesHierarchyAndNestedFields() throws Exception {
        var provinces = data(request("GET", "/api/v1/job-locations", null, null), 200);
        long province = provinces.get(0).path("id").asLong(), other = provinces.get(1).path("id").asLong();
        long ward = data(request("GET", "/api/v1/job-locations?parentId=" + other, null, null), 200).get(0).path("id").asLong();
        for (String addresses : List.of("[null]", "[{}]", "[{\"provinceId\":-1}]", "[{\"provinceId\":999999999}]",
                "[{\"provinceId\":" + ward + "}]", "[{\"provinceId\":" + province + ",\"wardId\":" + ward + "}]",
                "[{\"provinceId\":" + province + ",\"wardId\":" + province + "}]")) {
            assertEquals(400, request("POST", "/api/v1/recruiter/jobs", structuredBody("Invalid", addresses), recruiterA).statusCode(), addresses);
        }
        assertEquals(400, request("GET", "/api/v1/job-locations?parentId=-1", null, null).statusCode());
        assertEquals(400, request("GET", "/api/v1/job-locations?parentId=999999999", null, null).statusCode());
        for (String query : List.of("provinceId=-1", "wardId=0", "districtId=abc",
                "provinceIds=-1", "provinceIds=0", "provinceIds=abc", "provinceIds=1&provinceIds=-1",
                "provinceIds=1,,2", "wardIds=-1", "wardIds=0", "wardIds=abc", "wardIds=1&wardIds=-1",
                "wardIds=1,,2"))
            assertEquals(400, request("GET", "/api/v1/jobs?" + query, null, null).statusCode());
        for (String query : List.of("wardIds=-1", "wardIds=0", "wardIds=abc", "wardIds=1&wardIds=-1", "wardIds=1,,2"))
            assertEquals(400, request("GET", "/api/v1/recruiter/jobs?" + query, null, recruiterA).statusCode());
    }
    @Test void legacyUpdatesPreserveLocationsAndExplicitEmptyArrayClearsThem() throws Exception {
        long province = jdbc.queryForObject("SELECT min(id) FROM jobs.locations WHERE type='PROVINCE'", Long.class);
        var job = command(create(structuredBody("Before", "[{\"provinceId\":" + province + "}]")), "publish");
        job = data(request("PUT", jobPath(job), fullBody("Legacy update", false).strip().replaceFirst("\\}$", ",\"version\":" + job.path("version").asLong() + "}"), recruiterA), 200);
        assertEquals(1, job.path("locations").size());
        assertNotEquals("Da Nang", job.path("location").asText());
        String body = fullBody("Cleared", false).strip().replaceFirst("\\}$", ",\"locations\":[],\"version\":" + job.path("version").asLong() + "}");
        job = data(request("PUT", jobPath(job), body, recruiterA), 200);
        assertEquals(0, job.path("locations").size());
        assertEquals("Da Nang", job.path("location").asText());
        assertEquals(0, data(request("GET", "/api/v1/jobs?companyId=" + COMPANY_A + "&provinceId=" + province, null, null), 200).path("totalElements").asLong());
    }

    @Test void publishesImmediatelyWithoutAdminApproval() throws Exception {
        var draft = create(fullBody("Immediate publication", false));
        assertEquals("DRAFT", draft.path("status").asText());
        assertTrue(draft.path("publishedAt").isNull());
        assertEquals(404, request("GET", publicPath(draft), null, null).statusCode());

        var active = command(draft, "publish");
        UUID id = UUID.fromString(active.path("jobPostId").asText());
        assertEquals("ACTIVE", active.path("status").asText());
        assertEquals(TEST_CLOCK.instant(), Instant.parse(active.path("publishedAt").asText()));
        assertEquals(draft.path("version").asLong() + 1, active.path("version").asLong());
        assertEquals(200, request("GET", publicPath(active), null, null).statusCode());
        assertEquals(1, data(request("GET", "/api/v1/jobs?companyId=" + COMPANY_A,
                null, null), 200).path("totalElements").asLong());
        assertTrue(eligibility.status(id).accepting());
        assertNull(jdbc.queryForObject("SELECT reviewed_by FROM jobs.job_posts WHERE job_post_id=?", UUID.class, id));
        assertNull(jdbc.queryForObject("SELECT reviewed_at FROM jobs.job_posts WHERE job_post_id=?", Timestamp.class, id));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM jobs.job_moderation_logs WHERE job_post_id=?", Integer.class, id));

        var paused = command(active, "pause");
        TEST_CLOCK.advance(60);
        var resumed = command(paused, "resume");
        assertEquals(active.path("publishedAt").asText(), resumed.path("publishedAt").asText());
    }

    @Test void legacyPendingAndRejectedJobsCanPublishWithoutApproval() throws Exception {
        for (String status : List.of("PENDING_REVIEW", "REJECTED")) {
            var draft = create(fullBody("Legacy " + status, false));
            UUID id = UUID.fromString(draft.path("jobPostId").asText());
            jdbc.update("UPDATE jobs.job_posts SET post_status=? WHERE job_post_id=?", status, id);
            var active = command(draft, "publish");
            assertEquals("ACTIVE", active.path("status").asText());
            assertEquals(TEST_CLOCK.instant(), Instant.parse(active.path("publishedAt").asText()));
            assertEquals(200, request("GET", publicPath(active), null, null).statusCode());
        }
    }

    @Test void recruiterCannotPublishOrResumeHiddenOrDeletedJobs() throws Exception {
        var active = published("Moderated publication", false);
        String admin = token(USER_A, "ADMIN", List.of());
        var hidden = data(request("PATCH", "/api/v1/admin/jobs/" + active.path("jobPostId").asText() + "/hide",
                "{\"reason\":\"Confirmed policy violation\"}", admin), 200);
        String version = "{\"version\":" + hidden.path("version").asLong() + "}";
        for (String action : List.of("publish", "resume")) {
            assertEquals(409, request("POST", jobPath(active) + "/" + action, version, recruiterA).statusCode());
        }
        assertEquals(404, request("GET", publicPath(active), null, null).statusCode());
        assertFalse(eligibility.status(UUID.fromString(active.path("jobPostId").asText())).accepting());

        var deleted = data(request("POST", "/api/v1/admin/jobs/" + active.path("jobPostId").asText() + "/soft-delete",
                "{\"reason\":\"Confirmed policy violation\"}", admin), 200);
        version = "{\"version\":" + deleted.path("version").asLong() + "}";
        assertEquals(404, request("POST", jobPath(active) + "/publish", version, recruiterA).statusCode());
        assertEquals(404, request("GET", publicPath(active), null, null).statusCode());
    }

    @Test void supportsWholeLifecycleAndReadOnlyPublicGet() throws Exception {
        var job = published("Lifecycle", false);
        String id = job.path("jobPostId").asText();
        var detail = data(request("GET", publicPath(job), null, null), 200);
        assertEquals(2, detail.path("skills").size());
        assertEquals(job.path("version").asLong(), detail.path("version").asLong());
        assertFalse(detail.has("createdBy"));
        long beforeVersion = job.path("version").asLong();
        request("GET", publicPath(job), null, null);
        assertEquals(beforeVersion, jdbc.queryForObject("SELECT version FROM jobs.job_posts WHERE job_post_id=?", Long.class, UUID.fromString(id)));
        assertEquals(0, jdbc.queryForObject("SELECT view_count FROM jobs.job_posts WHERE job_post_id=?", Long.class, UUID.fromString(id)));
        job = command(job, "pause");
        assertEquals(404, request("GET", publicPath(job), null, null).statusCode());
        job = command(job, "resume");
        assertEquals(200, request("GET", publicPath(job), null, null).statusCode());
        job = command(job, "close");
        assertEquals("CLOSED", job.path("status").asText());
        assertEquals("test close", job.path("closeReason").asText());
        assertEquals(404, request("GET", publicPath(job), null, null).statusCode());
        assertEquals(409, request("POST", jobPath(job) + "/resume", "{\"version\":" + job.path("version").asLong() + "}", recruiterA).statusCode());
    }
    @Test void blocksOtherCompaniesAndEnforcesPerActionPermissions() throws Exception {
        var job = create("{}");
        assertEquals(404, request("GET", jobPath(job), null, recruiterB).statusCode());
        assertEquals(404, request("PUT", jobPath(job), "{\"version\":0}", recruiterB).statusCode());
        assertEquals(404, request("DELETE", jobPath(job) + "?version=0", null, recruiterB).statusCode());
        assertEquals(404, request("POST", jobPath(job) + "/publish", "{\"version\":0}", recruiterB).statusCode());
        assertEquals(0, data(request("GET", "/api/v1/recruiter/jobs", null, recruiterB), 200).path("totalElements").asLong());
        String readOnly = token(USER_A, "RECRUITER", List.of("job_post:read"));
        assertEquals(200, request("GET", jobPath(job), null, readOnly).statusCode());
        assertEquals(403, request("PUT", jobPath(job), "{\"version\":0}", readOnly).statusCode());
        assertEquals(403, request("DELETE", jobPath(job) + "?version=0", null, readOnly).statusCode());
        assertEquals(403, request("POST", jobPath(job) + "/publish", "{\"version\":0}", readOnly).statusCode());
    }
    @Test void rejectsStaleVersionAndUpdatesSkillsByDifference() throws Exception {
        var job = create(fullBody("Before", false));
        var body = mapper.readTree(fullBody("After", true));
        ((tools.jackson.databind.node.ObjectNode) body).put("version", job.path("version").asLong());
        ((tools.jackson.databind.node.ObjectNode) body).putArray("skillIds").add(skillIds.get(0)).add(skillIds.get(2));
        var updated = data(request("PUT", jobPath(job), mapper.writeValueAsString(body), recruiterA), 200);
        assertTrue(updated.path("version").asLong() > job.path("version").asLong());
        assertEquals(2, updated.path("skillIds").size());
        UUID id = UUID.fromString(job.path("jobPostId").asText());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM jobs.job_requirement_skills WHERE job_post_id=? AND skill_id=?", Integer.class, id, skillIds.get(1)));
        assertEquals(409, request("PUT", jobPath(job), mapper.writeValueAsString(body), recruiterA).statusCode());
        assertEquals(409, request("DELETE", jobPath(job) + "?version=0", null, recruiterA).statusCode());
    }
    @Test void validatesPublishAndRollsBackInvalidActiveEdits() throws Exception {
        var incomplete = create("{}");
        var failure = request("POST", jobPath(incomplete) + "/publish", "{\"version\":0}", recruiterA);
        assertEquals(400, failure.statusCode());
        assertTrue(failure.body().contains("fieldErrors"));
        verification.put(COMPANY_A, "UNVERIFIED");
        var complete = create(fullBody("Verified only", false));
        assertEquals(403, request("POST", jobPath(complete) + "/publish", "{\"version\":0}", recruiterA).statusCode());
        verification.put(COMPANY_A, "VERIFIED");
        complete = command(complete, "publish");
        assertEquals(400, request("PUT", jobPath(complete), "{\"version\":" + complete.path("version").asLong() + "}", recruiterA).statusCode());
        var after = data(request("GET", jobPath(complete), null, recruiterA), 200);
        assertEquals("Verified only", after.path("title").asText());
        assertEquals(complete.path("version").asLong(), after.path("version").asLong());
    }
    @Test void softDeleteIsIdempotentAndImmediatelyHidesJob() throws Exception {
        var job = published("Deleted", false);
        var url = jobPath(job) + "?version=" + job.path("version").asLong();
        assertEquals(204, request("DELETE", url, null, recruiterA).statusCode());
        assertEquals(204, request("DELETE", url, null, recruiterA).statusCode());
        assertEquals(404, request("GET", jobPath(job), null, recruiterA).statusCode());
        assertEquals(404, request("GET", publicPath(job), null, null).statusCode());
        assertEquals(0, data(request("GET", "/api/v1/recruiter/jobs", null, recruiterA), 200).path("totalElements").asLong());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM jobs.job_posts WHERE company_id=? AND is_deleted AND deleted_at IS NOT NULL", Integer.class, COMPANY_A));
    }
    @Test void expiresAtExactDeadlineWithoutGetWritingAndBatchRunsOnce() throws Exception {
        var job = published("Deadline boundary", false);
        UUID id = UUID.fromString(job.path("jobPostId").asText());
        jdbc.update("UPDATE jobs.job_posts SET deadline=? WHERE job_post_id=?", Timestamp.from(TEST_CLOCK.instant()), id);
        assertEquals(404, request("GET", publicPath(job), null, null).statusCode());
        assertEquals("EXPIRED", data(request("GET", jobPath(job), null, recruiterA), 200).path("status").asText());
        assertEquals("ACTIVE", jdbc.queryForObject("SELECT post_status FROM jobs.job_posts WHERE job_post_id=?", String.class, id));
        assertEquals(1, data(request("GET", "/api/v1/recruiter/jobs?status=EXPIRED", null, recruiterA), 200).path("totalElements").asLong());
        maintenance().expire(); maintenance().expire();
        assertEquals("EXPIRED", jdbc.queryForObject("SELECT post_status FROM jobs.job_posts WHERE job_post_id=?", String.class, id));
        assertEquals(job.path("version").asLong() + 1, jdbc.queryForObject("SELECT version FROM jobs.job_posts WHERE job_post_id=?", Long.class, id));
    }
    @Test void verificationDoesNotExpireAndCompanyOutageDoesNotHideJobs() throws Exception {
        var job = published("Company visibility", false);
        assertEquals(200, request("GET", publicPath(job), null, null).statusCode());
        assertEquals(0, publicCompanyCalls.get());
        TEST_CLOCK.advance(121);
        assertEquals(200, request("GET", publicPath(job), null, null).statusCode());
        assertEquals(0, publicCompanyCalls.get());
        companyHttpStatus = 503; maintenance().refreshCompanies();
        assertEquals(200, request("GET", publicPath(job), null, null).statusCode());
        companyHttpStatus = 200;
        verification.put(COMPANY_A, "UNVERIFIED"); maintenance().refreshCompanies();
        assertEquals(404, request("GET", publicPath(job), null, null).statusCode());
        TEST_CLOCK.advance(31); verification.put(COMPANY_A, "VERIFIED"); maintenance().refreshCompanies();
        assertEquals(200, request("GET", publicPath(job), null, null).statusCode());
        TEST_CLOCK.advance(31); companyHttpStatus = 503; maintenance().refreshCompanies();
        assertEquals(200, request("GET", publicPath(job), null, null).statusCode());
    }
    @Test void filtersSalaryOverlapCurrencyKeywordAndPagination() throws Exception {
        published("100% Backend", false);
        published("Other position", true);
        String base = "/api/v1/jobs?companyId=" + COMPANY_A;
        assertEquals(1, data(request("GET", base + "&salaryMin=250&salaryMax=350&salaryCurrency=VND", null, null), 200).path("totalElements").asLong());
        assertEquals(0, data(request("GET", base + "&salaryMin=250&salaryCurrency=USD", null, null), 200).path("totalElements").asLong());
        assertEquals(1, data(request("GET", base + "&keyword=100%25&location=da%20nang&experienceLevel=JUNIOR&workMode=HYBRID&jobType=FULL_TIME&categoryId=" + category, null, null), 200).path("totalElements").asLong());
        var page0 = data(request("GET", base + "&size=1&page=0", null, null), 200);
        var page1 = data(request("GET", base + "&size=1&page=1", null, null), 200);
        assertEquals(2, page0.path("totalElements").asLong());
        assertNotEquals(page0.path("items").get(0).path("jobPostId").asText(), page1.path("items").get(0).path("jobPostId").asText());
        assertFalse(page0.path("items").get(0).has("description"));
    }
    @Test void validatesQueryParametersAndSupportsCatalogAndHealth() throws Exception {
        for (String query : List.of("size=0", "size=101", "page=-1", "page=10001", "sort=title,desc", "salaryMin=3", "salaryCurrency=usd", "salaryMin=5&salaryMax=2&salaryCurrency=VND", "workMode=BAD"))
            assertEquals(400, request("GET", "/api/v1/jobs?" + query, null, null).statusCode(), query);
        assertEquals(400, request("GET", "/api/v1/jobs/not-a-uuid", null, null).statusCode());
        assertEquals(200, request("GET", "/api/v1/job-categories", null, null).statusCode());
        assertTrue(data(request("GET", "/api/v1/skills?q=java", null, null), 200).path("totalElements").asLong() > 0);
        assertEquals(400, request("GET", "/api/v1/skills?size=0", null, null).statusCode());
        assertEquals(200, request("GET", "/health", null, null).statusCode());
        assertEquals(200, request("GET", "/ready", null, null).statusCode());
    }
    @Test void savesConcurrentlyWithoutDuplicatesAndIsolatesCandidateData() throws Exception {
        var job = published("Saved job", false);
        String body = "{\"jobPostId\":\"" + job.path("jobPostId").asText() + "\"}";
        try (var pool = Executors.newFixedThreadPool(6)) {
            List<Future<Integer>> calls = new ArrayList<>();
            for (int i = 0; i < 6; i++) calls.add(pool.submit(() -> request("POST", "/api/v1/saved-jobs", body, candidateA).statusCode()));
            for (var call : calls) assertEquals(200, call.get());
        }
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM jobs.saved_jobs WHERE user_id=? AND job_post_id=?", Integer.class, USER_A, UUID.fromString(job.path("jobPostId").asText())));
        assertEquals(1, data(request("GET", "/api/v1/saved-jobs", null, candidateA), 200).path("totalElements").asLong());
        assertEquals(0, data(request("GET", "/api/v1/saved-jobs", null, candidateB), 200).path("totalElements").asLong());
        String remove = "/api/v1/saved-jobs?jobPostId=" + job.path("jobPostId").asText();
        assertEquals(204, request("DELETE", remove, null, candidateB).statusCode());
        assertEquals(1, data(request("GET", "/api/v1/saved-jobs", null, candidateA), 200).path("totalElements").asLong());
        assertEquals(204, request("DELETE", remove, null, candidateA).statusCode());
        assertEquals(204, request("DELETE", remove, null, candidateA).statusCode());
    }
    @Test void savedJobsHideUnavailablePostsAndRequireCandidateRole() throws Exception {
        var draft = create("{}");
        assertEquals(404, request("POST", "/api/v1/saved-jobs", "{\"jobPostId\":\"" + draft.path("jobPostId").asText() + "\"}", candidateA).statusCode());
        var job = published("Saved visibility", true);
        String body = "{\"jobPostId\":\"" + job.path("jobPostId").asText() + "\"}";
        assertEquals(401, request("GET", "/api/v1/saved-jobs", null, null).statusCode());
        assertEquals(403, request("POST", "/api/v1/saved-jobs", body, recruiterA).statusCode());
        assertEquals(200, request("POST", "/api/v1/saved-jobs", body, candidateA).statusCode());
        job = command(job, "pause");
        assertEquals(0, data(request("GET", "/api/v1/saved-jobs", null, candidateA), 200).path("totalElements").asLong());
        job = command(job, "resume");
        assertEquals(1, data(request("GET", "/api/v1/saved-jobs", null, candidateA), 200).path("totalElements").asLong());
        assertEquals(400, request("GET", "/api/v1/saved-jobs?size=0", null, candidateA).statusCode());
    }
    @Test void rejectsInvalidTransitionsAndMissingCommandVersion() throws Exception {
        var draft = create(fullBody("Transitions", false));
        assertEquals(409, request("POST", jobPath(draft) + "/pause", "{\"version\":0}", recruiterA).statusCode());
        assertEquals(409, request("POST", jobPath(draft) + "/close", "{\"version\":0}", recruiterA).statusCode());
        assertEquals(400, request("POST", jobPath(draft) + "/publish", "{}", recruiterA).statusCode());
        assertEquals(400, request("DELETE", jobPath(draft), null, recruiterA).statusCode());
        var active = command(draft, "publish");
        assertEquals(409, request("POST", jobPath(active) + "/publish", "{\"version\":" + active.path("version").asLong() + "}", recruiterA).statusCode());
        UUID id = UUID.fromString(active.path("jobPostId").asText());
        jdbc.update("UPDATE jobs.job_posts SET deadline=? WHERE job_post_id=?", Timestamp.from(TEST_CLOCK.instant()), id);
        assertEquals(400, request("PUT", jobPath(active), "{\"version\":" + active.path("version").asLong() + "}", recruiterA).statusCode());
    }
    @Test void extendingExpiredJobSavesPausedUntilRecruiterResumes() throws Exception {
        var active = published("Extend deadline", false);
        UUID id = UUID.fromString(active.path("jobPostId").asText());
        jdbc.update("UPDATE jobs.job_posts SET deadline=? WHERE job_post_id=?", Timestamp.from(TEST_CLOCK.instant()), id);
        var update = (tools.jackson.databind.node.ObjectNode) mapper.readTree(fullBody("Extended deadline", false));
        update.put("version", active.path("version").asLong());
        var paused = data(request("PUT", jobPath(active), mapper.writeValueAsString(update), recruiterA), 200);
        assertEquals("PAUSED", paused.path("status").asText());
        assertEquals("Extended deadline", paused.path("title").asText());
        assertEquals("PAUSED", data(request("GET", jobPath(active), null, recruiterA), 200).path("status").asText());
        assertEquals("ACTIVE", command(paused, "resume").path("status").asText());
    }
    @Test void publishesNegotiableSalaryWithoutRangeAndRequiresRangeOtherwise() throws Exception {
        var body = (tools.jackson.databind.node.ObjectNode) mapper.readTree(fullBody("Negotiable", true));
        body.remove("salaryMin"); body.remove("salaryMax");
        var active = command(create(mapper.writeValueAsString(body)), "publish");
        assertEquals("ACTIVE", active.path("status").asText());
        body.put("isSalaryNegotiable", false);
        var missingRange = create(mapper.writeValueAsString(body));
        assertEquals(400, request("POST", jobPath(missingRange) + "/publish", "{\"version\":0}", recruiterA).statusCode());
    }
    @Test void expirationIsSafeWhenTwoWorkersRunTogether() throws Exception {
        var job = published("Two workers", false);
        UUID id = UUID.fromString(job.path("jobPostId").asText());
        jdbc.update("UPDATE jobs.job_posts SET deadline=? WHERE job_post_id=?", Timestamp.from(TEST_CLOCK.instant()), id);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> maintenance().expire());
            var second = pool.submit(() -> maintenance().expire());
            first.get(); second.get();
        }
        assertEquals(job.path("version").asLong() + 1, jdbc.queryForObject("SELECT version FROM jobs.job_posts WHERE job_post_id=?", Long.class, id));
    }
    @Test void listQueriesDoNotGrowPerJob() throws Exception {
        long province = jdbc.queryForObject("SELECT min(id) FROM jobs.locations WHERE type='PROVINCE'", Long.class);
        for (int i = 0; i < 5; i++) command(create(structuredBody("Query count " + i,
                "[{\"provinceId\":" + province + "}]")), "publish");
        var statistics = entityManagerFactory.unwrap(org.hibernate.SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            var result = data(request("GET", "/api/v1/jobs?companyId=" + COMPANY_A + "&size=2", null, null), 200);
            assertEquals(5, result.path("totalElements").asLong());
            assertTrue(statistics.getPrepareStatementCount() <= 3, "Public list must use page, count and one batch for locations");
            statistics.clear();
            data(request("GET", "/api/v1/recruiter/jobs?size=2", null, recruiterA), 200);
            assertTrue(statistics.getPrepareStatementCount() <= 4, "Recruiter list must batch skills and locations");
            statistics.clear();
            data(request("GET", "/api/v1/jobs?companyId=" + COMPANY_A + "&size=4", null, null), 200);
            assertTrue(statistics.getPrepareStatementCount() <= 3, "More jobs must not add per-job location queries");
            statistics.clear();
            data(request("GET", "/api/v1/recruiter/jobs?size=4", null, recruiterA), 200);
            assertTrue(statistics.getPrepareStatementCount() <= 4, "More recruiter jobs must not add per-job association queries");
        } finally { statistics.setStatisticsEnabled(false); }
    }
    @Autowired jakarta.persistence.EntityManagerFactory entityManagerFactory;
}
