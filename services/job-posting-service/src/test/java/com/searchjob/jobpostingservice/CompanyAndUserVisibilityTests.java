package com.searchjob.jobpostingservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.searchjob.jobpostingservice.application.command.JobPostCreationRequest;
import com.searchjob.jobpostingservice.application.exception.JobException;
import com.searchjob.jobpostingservice.application.port.AdministrativeLocationRepository;
import com.searchjob.jobpostingservice.application.port.CacheInvalidationPort;
import com.searchjob.jobpostingservice.application.port.CompanyPort;
import com.searchjob.jobpostingservice.application.port.CompanyVisibilityPort;
import com.searchjob.jobpostingservice.application.port.JobCategoryRepository;
import com.searchjob.jobpostingservice.application.port.JobCommandStore;
import com.searchjob.jobpostingservice.application.port.JobMaintenancePort;
import com.searchjob.jobpostingservice.application.port.SkillRepository;
import com.searchjob.jobpostingservice.application.port.UserVisibilityPort;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.application.service.JobLocationService;
import com.searchjob.jobpostingservice.application.service.JobMaintenanceService;
import com.searchjob.jobpostingservice.application.service.JobPostService;
import com.searchjob.jobpostingservice.domain.model.AdministrativeLocation;
import com.searchjob.jobpostingservice.domain.model.JobCategory;
import com.searchjob.jobpostingservice.domain.model.JobPost;
import com.searchjob.jobpostingservice.domain.model.Skill;
import com.searchjob.jobpostingservice.infrastructure.client.CompanyClient;
import com.searchjob.jobpostingservice.infrastructure.messaging.CompanyAndUserEventsConsumer;
import com.searchjob.jobpostingservice.infrastructure.messaging.IndustryEventConsumer;
import com.searchjob.jobpostingservice.infrastructure.persistence.CompanyVisibilityService;
import com.searchjob.jobpostingservice.infrastructure.persistence.adapter.JobMaintenancePersistenceAdapter;
import com.searchjob.jobpostingservice.infrastructure.search.CdcEvent;
import com.searchjob.jobpostingservice.infrastructure.search.JobProjectionSource;
import com.sun.net.httpserver.HttpServer;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import tools.jackson.databind.ObjectMapper;

class CompanyAndUserVisibilityTests {

    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");

    private RecordingCompanyVisibility companyVisibility;
    private InMemoryUserVisibility userVisibility;
    private CompanyAndUserEventsConsumer consumer;
    private JobPostService jobPostService;

    @BeforeEach
    void setUp() {
        companyVisibility = new RecordingCompanyVisibility();
        userVisibility = new InMemoryUserVisibility();
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        consumer = new CompanyAndUserEventsConsumer(
                new ObjectMapper(), companyVisibility, userVisibility, clock);

        jobPostService = new JobPostService(
                new InMemoryJobStore(),
                new StubCategoryRepo(),
                new StubSkillRepo(),
                companyVisibility,
                userVisibility,
                (userId, jobId) -> {},
                clock,
                new JobLocationService(new StubLocationRepo()));
    }

    @Test
    void consumerUpdatesCompanyAndUserVisibilityFromEvents() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        // Past event timestamp is clamped to clock.instant() so outbox lag cannot drop events.
        consumer.consumeCompanyEvent("""
                {"event_type":"company.suspended","timestamp":"2026-11-30T09:59:50Z","payload":{"company_id":"%s"}}
                """.formatted(companyId));
        assertThat(companyVisibility.statusByCompany.get(companyId)).isEqualTo("SUSPENDED");
        assertThat(companyVisibility.observedAtByCompany.get(companyId)).isEqualTo(NOW);

        // Restoring without verification_status must NOT flip eligible to true.
        consumer.consumeCompanyEvent("""
                {"event_type":"company.restored","timestamp":"2026-11-30T10:05:00Z","payload":{"company_id":"%s"}}
                """.formatted(companyId));
        assertThat(companyVisibility.statusByCompany.get(companyId)).isEqualTo("ACTIVE");
        assertThat(companyVisibility.eligibleByCompany).doesNotContainKey(companyId);

        // Restoring a PENDING company with verification_status preserves eligible=false.
        consumer.consumeCompanyEvent("""
                {"event_type":"company.restored","timestamp":"2026-11-30T10:06:00Z","payload":{"company_id":"%s","status":"ACTIVE","verification_status":"PENDING"}}
                """.formatted(companyId));
        assertThat(companyVisibility.statusByCompany.get(companyId)).isEqualTo("ACTIVE");
        assertThat(companyVisibility.eligibleByCompany.get(companyId)).isFalse();

        // Restoring a VERIFIED company sets eligible=true and status=ACTIVE.
        consumer.consumeCompanyEvent("""
                {"event_type":"company.restored","timestamp":"2026-11-30T10:07:00Z","payload":{"company_id":"%s","status":"ACTIVE","verification_status":"VERIFIED"}}
                """.formatted(companyId));
        assertThat(companyVisibility.statusByCompany.get(companyId)).isEqualTo("ACTIVE");
        assertThat(companyVisibility.eligibleByCompany.get(companyId)).isTrue();

        // Verification updates adjust eligibility directly.
        consumer.consumeCompanyEvent("""
                {"event_type":"company.verification_updated","timestamp":"2026-11-30T10:08:00Z","payload":{"company_id":"%s","verification_status":"REJECTED"}}
                """.formatted(companyId));
        assertThat(companyVisibility.eligibleByCompany.get(companyId)).isFalse();

        consumer.consumeAuthEvent("""
                {"event_type":"UserLocked","payload":{"userId":"%s"}}
                """.formatted(userId));
        assertThat(userVisibility.isLocked(userId)).isTrue();

        consumer.consumeAuthEvent("""
                {"event_type":"UserUnlocked","payload":{"userId":"%s"}}
                """.formatted(userId));
        assertThat(userVisibility.isLocked(userId)).isFalse();

        consumer.consumeAuthEvent("""
                {"event_type":"UserDeleted","payload":{"userId":"%s"}}
                """.formatted(userId));
        assertThat(userVisibility.isLocked(userId)).isTrue();
    }

    @Test
    void kafkaListenersUseDistinctNonBlankConsumerGroups() throws Exception {
        Method industryMethod = IndustryEventConsumer.class.getMethod("consume", String.class);
        Method companyMethod = CompanyAndUserEventsConsumer.class.getMethod("consumeCompanyEvent", String.class);
        Method authMethod = CompanyAndUserEventsConsumer.class.getMethod("consumeAuthEvent", String.class);

        String industryGroup = industryMethod.getAnnotation(KafkaListener.class).groupId();
        String companyGroup = companyMethod.getAnnotation(KafkaListener.class).groupId();
        String authGroup = authMethod.getAnnotation(KafkaListener.class).groupId();

        assertThat(industryGroup).isNotBlank();
        assertThat(companyGroup).isNotBlank();
        assertThat(authGroup).isNotBlank();
        assertThat(Set.of(industryGroup, companyGroup, authGroup)).hasSize(3);
    }

    @Test
    void maintenanceMarksNotFoundCompanySuspendedAndEvictsCache() {
        UUID suspendedCompany = UUID.randomUUID();
        UUID unavailableCompany = UUID.randomUUID();
        UUID activeCompany = UUID.randomUUID();
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

        List<String> invalidatedCaches = new ArrayList<>();
        CacheInvalidationPort caches = names -> invalidatedCaches.addAll(List.of(names));

        Map<UUID, Object> responses = new HashMap<>();
        responses.put(suspendedCompany, new JobException(JobException.FailureType.NOT_FOUND, "COMPANY_NOT_FOUND", "Not found"));
        responses.put(unavailableCompany, new JobException(JobException.FailureType.UNAVAILABLE, "COMPANY_UNAVAILABLE", "503"));
        responses.put(activeCompany, new CompanyPort.Company(activeCompany, "VERIFIED", "ACTIVE", "Active Corp"));

        CompanyPort companyPort = new CompanyPort() {
            @Override public Company getOwn(String authorization) { throw new UnsupportedOperationException(); }
            @Override public Company getPublic(UUID id) {
                Object outcome = responses.get(id);
                if (outcome instanceof RuntimeException ex) throw ex;
                return (Company) outcome;
            }
            @Override public Industry getIndustry(Long id) { throw new UnsupportedOperationException(); }
            @Override public List<Industry> getIndustries() { throw new UnsupportedOperationException(); }
        };

        // Only unavailableCompany: should preserve visibility and not invalidate cache.
        JobMaintenancePort onlyUnavailable = new JobMaintenancePort() {
            @Override public void expireDue(Instant now) {}
            @Override public List<UUID> companiesToRefresh(Instant now) { return List.of(unavailableCompany); }
        };
        new JobMaintenanceService(onlyUnavailable, companyPort, companyVisibility, clock, caches).refreshCompanies();
        assertThat(companyVisibility.statusByCompany).doesNotContainKey(unavailableCompany);
        assertThat(invalidatedCaches).isEmpty();

        // 404 suspended + 200 active: updates both and evicts jobSearch.
        JobMaintenancePort mixed = new JobMaintenancePort() {
            @Override public void expireDue(Instant now) {}
            @Override public List<UUID> companiesToRefresh(Instant now) { return List.of(suspendedCompany, activeCompany); }
        };
        new JobMaintenanceService(mixed, companyPort, companyVisibility, clock, caches).refreshCompanies();
        assertThat(companyVisibility.statusByCompany.get(suspendedCompany)).isEqualTo("SUSPENDED");
        assertThat(companyVisibility.eligibleByCompany).doesNotContainKey(suspendedCompany);
        assertThat(companyVisibility.statusByCompany.get(activeCompany)).isEqualTo("ACTIVE");
        assertThat(companyVisibility.eligibleByCompany.get(activeCompany)).isTrue();
        assertThat(invalidatedCaches).containsExactly("jobSearch");
    }

    @Test
    void companyClientDistinguishes404FromOutages() throws Exception {
        UUID companyId = UUID.randomUUID();
        AtomicInteger status = new AtomicInteger(200);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/companies/", exchange -> {
            byte[] body = status.get() == 200
                    ? ("{\"data\":{\"id\":\"" + companyId + "\",\"verificationStatus\":\"VERIFIED\",\"status\":\"ACTIVE\",\"name\":\"Acme\"}}")
                            .getBytes(StandardCharsets.UTF_8)
                    : "{\"error\":{\"code\":\"ERR\"}}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status.get(), body.length);
            try (var out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        try {
            CompanyClient client = new CompanyClient(
                    "http://127.0.0.1:" + server.getAddress().getPort(),
                    Duration.ofSeconds(2),
                    Duration.ofSeconds(2));

            CompanyPort.Company active = client.getPublic(companyId);
            assertThat(active.verificationStatus()).isEqualTo("VERIFIED");
            assertThat(active.status()).isEqualTo("ACTIVE");

            status.set(404);
            assertThatThrownBy(() -> client.getPublic(companyId))
                    .isInstanceOf(JobException.class)
                    .satisfies(ex -> {
                        JobException je = (JobException) ex;
                        assertThat(je.getType()).isEqualTo(JobException.FailureType.NOT_FOUND);
                        assertThat(je.getCode()).isEqualTo("COMPANY_NOT_FOUND");
                    });

            status.set(503);
            assertThatThrownBy(() -> client.getPublic(companyId))
                    .isInstanceOf(JobException.class)
                    .satisfies(ex -> {
                        JobException je = (JobException) ex;
                        assertThat(je.getType()).isEqualTo(JobException.FailureType.UNAVAILABLE);
                        assertThat(je.getCode()).isEqualTo("COMPANY_UNAVAILABLE");
                    });
        } finally {
            server.stop(0);
        }
    }

    @Test
    void companyVisibilityServicePreservesVerificationEligibilityOnStatusChange() {
        List<String> capturedSql = new ArrayList<>();
        List<Object[]> capturedArgs = new ArrayList<>();
        JdbcTemplate jdbc = new JdbcTemplate() {
            @Override
            public int update(String sql, Object... args) {
                capturedSql.add(sql);
                capturedArgs.add(args);
                return 1;
            }
        };
        CompanyVisibilityService service = new CompanyVisibilityService(jdbc, Clock.fixed(NOW, ZoneOffset.UTC));
        UUID companyId = UUID.randomUUID();

        service.recordStatus(companyId, "SUSPENDED", NOW);
        service.recordStatus(companyId, "ACTIVE", NOW);
        service.record(companyId, true, "ACTIVE", NOW);

        assertThat(capturedSql.get(0)).contains("VALUES (?,FALSE,?,?)");
        assertThat(capturedSql.get(0)).doesNotContain("eligible=excluded.eligible");
        assertThat(capturedArgs.get(0)[1]).isEqualTo("SUSPENDED");
        assertThat(capturedArgs.get(1)[1]).isEqualTo("ACTIVE");
        assertThat(capturedSql.get(2)).contains("eligible=excluded.eligible");
        assertThat(capturedSql.get(2)).contains("company_status=excluded.company_status");
    }

    @Test
    void cdcEventParsesCompanyAndUserVisibilityTables() {
        ObjectMapper mapper = new ObjectMapper();
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        CdcEvent companyEvent = CdcEvent.parse("""
                {"op":"u","source":{"schema":"jobs","table":"company_visibility","lsn":12345},
                 "before":{"company_id":"%s","eligible":true,"company_status":"ACTIVE"},
                 "after":{"company_id":"%s","eligible":true,"company_status":"SUSPENDED"}}
                """.formatted(companyId, companyId), mapper);
        assertThat(companyEvent.table()).isEqualTo("company_visibility");
        assertThat(companyEvent.values("company_id")).containsExactly(companyId.toString());

        CdcEvent userEvent = CdcEvent.parse("""
                {"op":"c","source":{"schema":"jobs","table":"user_visibility","lsn":12346},
                 "after":{"user_id":"%s","locked":true}}
                """.formatted(userId), mapper);
        assertThat(userEvent.table()).isEqualTo("user_visibility");
        assertThat(userEvent.values("user_id")).containsExactly(userId.toString());
    }

    @Test
    void should_skipCompanyVisibilityReindex_when_onlyCheckedAtChanges() {
        ObjectMapper mapper = new ObjectMapper();
        UUID companyId = UUID.randomUUID();
        AtomicInteger queryCount = new AtomicInteger();
        JdbcTemplate jdbc = new JdbcTemplate() {
            @Override
            public <T> List<T> queryForList(String sql, Class<T> elementType, Object... args) {
                queryCount.incrementAndGet();
                return List.of();
            }
        };
        JobProjectionSource source = new JobProjectionSource(null, jdbc);

        CdcEvent timestampOnly = CdcEvent.parse("""
                {"op":"u","source":{"schema":"jobs","table":"company_visibility","lsn":20001},
                 "before":{"company_id":"%s","eligible":true,"company_status":"ACTIVE","checked_at":"2026-12-17T00:00:00Z"},
                 "after":{"company_id":"%s","eligible":true,"company_status":"ACTIVE","checked_at":"2026-12-17T00:15:00Z"}}
                """.formatted(companyId, companyId), mapper);
        assertThat(timestampOnly.isCompanyVisibilityUnchanged()).isTrue();
        assertThat(source.affected(timestampOnly)).isEmpty();
        assertThat(queryCount.get()).isZero();
    }

    @Test
    void should_reindexCompanyJobs_when_companyVisibilityChangesOrRowInsertedOrDeleted() {
        ObjectMapper mapper = new ObjectMapper();
        UUID companyId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        AtomicInteger queryCount = new AtomicInteger();
        JdbcTemplate jdbc = new JdbcTemplate() {
            @Override
            @SuppressWarnings("unchecked")
            public <T> List<T> queryForList(String sql, Class<T> elementType, Object... args) {
                queryCount.incrementAndGet();
                return (List<T>) List.of(jobId);
            }
        };
        JobProjectionSource source = new JobProjectionSource(null, jdbc);

        CdcEvent statusChanged = CdcEvent.parse("""
                {"op":"u","source":{"schema":"jobs","table":"company_visibility","lsn":20002},
                 "before":{"company_id":"%s","eligible":true,"company_status":"ACTIVE","checked_at":"2026-12-17T00:00:00Z"},
                 "after":{"company_id":"%s","eligible":true,"company_status":"SUSPENDED","checked_at":"2026-12-17T00:15:00Z"}}
                """.formatted(companyId, companyId), mapper);
        CdcEvent eligibilityChanged = CdcEvent.parse("""
                {"op":"u","source":{"schema":"jobs","table":"company_visibility","lsn":20003},
                 "before":{"company_id":"%s","eligible":true,"company_status":"ACTIVE"},
                 "after":{"company_id":"%s","eligible":false,"company_status":"ACTIVE"}}
                """.formatted(companyId, companyId), mapper);
        CdcEvent inserted = CdcEvent.parse("""
                {"op":"c","source":{"schema":"jobs","table":"company_visibility","lsn":20004},
                 "after":{"company_id":"%s","eligible":true,"company_status":"ACTIVE"}}
                """.formatted(companyId), mapper);
        CdcEvent deleted = CdcEvent.parse("""
                {"op":"d","source":{"schema":"jobs","table":"company_visibility","lsn":20005},
                 "before":{"company_id":"%s","eligible":true,"company_status":"ACTIVE"}}
                """.formatted(companyId), mapper);

        for (CdcEvent event : List.of(statusChanged, eligibilityChanged, inserted, deleted)) {
            assertThat(event.isCompanyVisibilityUnchanged()).isFalse();
            assertThat(source.affected(event)).containsExactly(jobId);
        }
        assertThat(queryCount.get()).isEqualTo(4);
    }

    @Test
    void should_useConfiguredStaleThreshold_when_queryingCompaniesToRefresh() {
        List<Object[]> capturedArgs = new ArrayList<>();
        JdbcTemplate jdbc = new JdbcTemplate() {
            @Override
            public <T> List<T> query(String sql, org.springframework.jdbc.core.RowMapper<T> rowMapper, Object... args) {
                capturedArgs.add(args);
                return List.of();
            }
        };

        var adapter = new JobMaintenancePersistenceAdapter(jdbc, 900_000L);
        adapter.companiesToRefresh(NOW);

        assertThat(capturedArgs).hasSize(1);
        assertThat(capturedArgs.get(0)[0]).isEqualTo(Timestamp.from(NOW));
        assertThat(capturedArgs.get(0)[1]).isEqualTo(Timestamp.from(NOW.minusMillis(900_000L)));
    }

    @Test
    void lockedUserAndSuspendedCompanyCannotCreateJob() {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        var request = new JobPostCreationRequest();
        request.setTitle("Backend Engineer");
        request.setSkillIds(List.of());

        userVisibility.setLocked(userId, true);
        assertThatThrownBy(() -> jobPostService.createDraft(
                userId, new CompanyPort.Company(companyId, "VERIFIED", "ACTIVE", "Acme"), request))
                .isInstanceOf(JobException.class)
                .extracting(e -> ((JobException) e).getCode())
                .isEqualTo("ACCOUNT_LOCKED");

        userVisibility.setLocked(userId, false);
        assertThatThrownBy(() -> jobPostService.createDraft(
                userId, new CompanyPort.Company(companyId, "VERIFIED", "SUSPENDED", "Acme"), request))
                .isInstanceOf(JobException.class)
                .extracting(e -> ((JobException) e).getCode())
                .isEqualTo("COMPANY_SUSPENDED");
    }

    static class RecordingCompanyVisibility implements CompanyVisibilityPort {
        final Map<UUID, String> statusByCompany = new HashMap<>();
        final Map<UUID, Boolean> eligibleByCompany = new HashMap<>();
        final Map<UUID, Instant> observedAtByCompany = new HashMap<>();

        @Override
        public void record(UUID companyId, boolean eligible, Instant observedAt) {
            eligibleByCompany.put(companyId, eligible);
            observedAtByCompany.put(companyId, observedAt);
        }

        @Override
        public void record(UUID companyId, boolean eligible, String companyStatus, Instant observedAt) {
            eligibleByCompany.put(companyId, eligible);
            statusByCompany.put(companyId, companyStatus);
            observedAtByCompany.put(companyId, observedAt);
        }

        @Override
        public void recordStatus(UUID companyId, String companyStatus, Instant observedAt) {
            statusByCompany.put(companyId, companyStatus);
            observedAtByCompany.put(companyId, observedAt);
        }
    }

    static class InMemoryUserVisibility implements UserVisibilityPort {
        final Map<UUID, Boolean> locked = new HashMap<>();

        @Override
        public boolean isLocked(UUID userId) {
            return Boolean.TRUE.equals(locked.get(userId));
        }

        @Override
        public void setLocked(UUID userId, boolean value) {
            locked.put(userId, value);
        }
    }

    static class InMemoryJobStore implements JobCommandStore {
        @Override public boolean existsByCategory_CategoryId(Long id) { return false; }
        @Override public Optional<JobPost> findById(UUID id) { return Optional.empty(); }
        @Override public Optional<JobPost> findByJobPostIdAndCompanyId(UUID id, UUID companyId) { return Optional.empty(); }
        @Override public Optional<JobPost> findVisible(UUID id, Instant now) { return Optional.empty(); }
        @Override public boolean isVisible(UUID id, Instant now) { return false; }
        @Override public JobPost saveAndFlush(JobPost job) { return job; }
    }

    static class StubCategoryRepo implements JobCategoryRepository {
        @Override public Optional<JobCategory> findById(Long id) { return Optional.empty(); }
        @Override public List<JobCategory> findActive() { return List.of(); }
        @Override public PageResponse<JobCategory> search(String keyword, Long industryId, Boolean active, int page, int size) { return new PageResponse<>(List.of(), 0, size, 0, 0); }
        @Override public boolean existsByCategoryNameIgnoreCase(String name) { return false; }
        @Override public boolean existsByCategoryNameIgnoreCaseAndCategoryIdNot(String name, Long id) { return false; }
        @Override public JobCategory saveAndFlush(JobCategory category) { return category; }
        @Override public void delete(JobCategory category) {}
        @Override public void flush() {}
        @Override public int detachIndustry(Long id) { return 0; }
    }

    static class StubSkillRepo implements SkillRepository {
        @Override public Optional<Skill> findById(Long id) { return Optional.empty(); }
        @Override public List<Skill> findAllById(Iterable<Long> ids) { return List.of(); }
        @Override public boolean existsBySkillNameIgnoreCase(String name) { return false; }
        @Override public boolean existsBySkillNameIgnoreCaseAndSkillIdNot(String name, Long id) { return false; }
        @Override public PageResponse<Skill> search(String keyword, int page, int size) { return new PageResponse<>(List.of(), 0, size, 0, 0); }
        @Override public Skill saveAndFlush(Skill skill) { return skill; }
        @Override public void delete(Skill skill) {}
        @Override public void flush() {}
    }

    static class StubLocationRepo implements AdministrativeLocationRepository {
        @Override public boolean existsById(Long id) { return false; }
        @Override public Optional<AdministrativeLocation> findById(Long id) { return Optional.empty(); }
        @Override public List<AdministrativeLocation> findByParentIdIsNullOrderByNameAscIdAsc() { return List.of(); }
        @Override public List<AdministrativeLocation> findByParentIdOrderByNameAscIdAsc(Long id) { return List.of(); }
    }
}
