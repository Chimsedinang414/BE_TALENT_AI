package com.searchjob.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.company.adapter.in.web.InternalCompanyController;
import com.searchjob.company.adapter.out.messaging.CompanyEventOutbox;
import com.searchjob.company.application.dto.request.CompanySearchRequest;
import com.searchjob.company.application.dto.request.CompanyUpsertRequest;
import com.searchjob.company.application.dto.response.AdminCompanyPageResponse;
import com.searchjob.company.application.dto.response.AdminCompanyResponse;
import com.searchjob.company.application.dto.response.CompanyResponse;
import com.searchjob.company.application.dto.response.CompanyResponseMapper;
import com.searchjob.company.application.dto.response.CompanySearchResponse;
import com.searchjob.company.application.model.PageQuery;
import com.searchjob.company.application.model.PageResult;
import com.searchjob.company.application.model.RequestContext;
import com.searchjob.company.application.port.out.AuditLogWriter;
import com.searchjob.company.application.port.out.CompanyCommandStore;
import com.searchjob.company.application.port.out.CompanyEvents;
import com.searchjob.company.application.port.out.CompanyQueries;
import com.searchjob.company.application.port.out.IndustryRepository;
import com.searchjob.company.application.port.out.LocationRepository;
import com.searchjob.company.application.service.CompanyQueryService;
import com.searchjob.company.application.service.CompanyService;
import com.searchjob.company.domain.exception.CompanyException;
import com.searchjob.company.domain.exception.FailureType;
import com.searchjob.company.domain.model.Company;
import com.searchjob.company.domain.model.CompanyStatus;
import com.searchjob.company.domain.model.Industry;
import com.searchjob.company.domain.model.Location;
import com.searchjob.company.domain.model.VerificationStatus;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class CompanySuspensionTests {

    private static final RequestContext CTX = new RequestContext("127.0.0.1", "JUnit");

    private InMemoryCompanyStore store;
    private RecordingEvents events;
    private RecordingAuditLogWriter auditLogs;
    private CompanyService companyService;
    private CompanyQueryService queryService;

    private UUID ownerId;
    private UUID adminId;
    private UUID companyId;

    @BeforeEach
    void setUp() {
        store = new InMemoryCompanyStore();
        events = new RecordingEvents();
        auditLogs = new RecordingAuditLogWriter();

        IndustryRepository industries = new StubIndustryRepository();
        LocationRepository locations = new StubLocationRepository();

        companyService = new CompanyService(store, industries, locations, events, auditLogs);
        queryService = new CompanyQueryService(new InMemoryCompanyQueries(store));

        ownerId = UUID.randomUUID();
        adminId = UUID.randomUUID();
        companyId = UUID.randomUUID();

        Company company = new Company();
        company.setId(companyId);
        company.setUserId(ownerId);
        company.setName("TalentAI Corp");
        company.setDescription("Tech company");
        company.setTaxCode("0101234567");
        company.setVerificationStatus(VerificationStatus.VERIFIED);
        company.setStatus(CompanyStatus.ACTIVE);
        store.saveAndFlush(company);
    }

    @Test
    void suspendAndRestorePreserveVerificationStatusAndEmitEvents() {
        CompanyResponse suspended = companyService.suspendCompany(
                companyId, adminId, "Vi phạm quy định tuyển dụng", CTX);

        assertThat(suspended.status()).isEqualTo(CompanyStatus.SUSPENDED);
        assertThat(suspended.suspendedAt()).isNotNull();
        assertThat(suspended.verificationStatus()).isEqualTo(VerificationStatus.VERIFIED);
        assertThat(events.recorded).containsExactly("SUSPEND:" + companyId);
        assertThat(auditLogs.actions).containsExactly("SUSPEND");

        // Public getPublic must hide suspended company
        assertThatThrownBy(() -> queryService.getPublic(companyId))
                .isInstanceOf(CompanyException.class)
                .extracting(e -> ((CompanyException) e).getCode())
                .isEqualTo("COMPANY_NOT_FOUND");

        // Owner getOwn still sees status + suspendedAt
        CompanyResponse own = queryService.getOwn(ownerId);
        assertThat(own.status()).isEqualTo(CompanyStatus.SUSPENDED);
        assertThat(own.suspendedAt()).isNotNull();

        // Owner write must fail with 403 COMPANY_SUSPENDED
        CompanyUpsertRequest upsert = new CompanyUpsertRequest(
                "TalentAI Corp", "Updated", "0101234567", null, null, null, null, null, null, null, null);
        assertThatThrownBy(() -> companyService.upsert(ownerId, upsert))
                .isInstanceOf(CompanyException.class)
                .satisfies(ex -> {
                    CompanyException ce = (CompanyException) ex;
                    assertThat(ce.getStatus()).isEqualTo(FailureType.FORBIDDEN);
                    assertThat(ce.getCode()).isEqualTo("COMPANY_SUSPENDED");
                });

        // Admin verify/reject while suspended must fail with 409 COMPANY_SUSPENDED
        assertThatThrownBy(() -> companyService.decideVerification(companyId, VerificationStatus.REJECTED))
                .isInstanceOf(CompanyException.class)
                .satisfies(ex -> {
                    CompanyException ce = (CompanyException) ex;
                    assertThat(ce.getStatus()).isEqualTo(FailureType.CONFLICT);
                    assertThat(ce.getCode()).isEqualTo("COMPANY_SUSPENDED");
                });

        // Duplicate suspend fails with 409 COMPANY_ALREADY_SUSPENDED
        assertThatThrownBy(() -> companyService.suspendCompany(
                companyId, adminId, "Suspend again", CTX))
                .isInstanceOf(CompanyException.class)
                .extracting(e -> ((CompanyException) e).getCode())
                .isEqualTo("COMPANY_ALREADY_SUSPENDED");

        // Restore brings back ACTIVE and preserves VERIFIED
        CompanyResponse restored = companyService.restoreCompany(
                companyId, adminId, "Đã khắc phục vi phạm", CTX);
        assertThat(restored.status()).isEqualTo(CompanyStatus.ACTIVE);
        assertThat(restored.suspendedAt()).isNull();
        assertThat(restored.verificationStatus()).isEqualTo(VerificationStatus.VERIFIED);
        assertThat(events.recorded).containsExactly("SUSPEND:" + companyId, "RESTORE:" + companyId);
        assertThat(auditLogs.actions).containsExactly("SUSPEND", "RESTORE");

        assertThat(queryService.getPublic(companyId).status()).isEqualTo(CompanyStatus.ACTIVE);
    }

    @Test
    void restoreWhenNotSuspendedFailsWithConflict() {
        assertThatThrownBy(() -> companyService.restoreCompany(
                companyId, adminId, "Not suspended", CTX))
                .isInstanceOf(CompanyException.class)
                .extracting(e -> ((CompanyException) e).getCode())
                .isEqualTo("COMPANY_NOT_SUSPENDED");
    }

    @Test
    void adminQueriesExposeOwnerUserIdAndSuspendedCompaniesWhilePublicRemainsHidden() {
        AdminCompanyPageResponse byOwner = queryService.listAdminCompanies(
                null, null, ownerId, null, 0, 20);
        assertThat(byOwner.content()).singleElement().satisfies(c -> {
            assertThat(c.id()).isEqualTo(companyId);
            assertThat(c.ownerUserId()).isEqualTo(ownerId);
        });
        assertThat(queryService.listAdminCompanies(null, null, UUID.randomUUID(), null, 0, 20).content())
                .isEmpty();

        companyService.suspendCompany(companyId, adminId, "Vi phạm thông tin tuyển dụng", CTX);

        AdminCompanyResponse adminDetail = queryService.getAdminById(companyId);
        assertThat(adminDetail.ownerUserId()).isEqualTo(ownerId);
        assertThat(adminDetail.status()).isEqualTo(CompanyStatus.SUSPENDED);

        assertThatThrownBy(() -> queryService.getPublic(companyId))
                .isInstanceOf(CompanyException.class)
                .extracting(e -> ((CompanyException) e).getCode())
                .isEqualTo("COMPANY_NOT_FOUND");
    }

    @Test
    void internalOwnedByEndpointReturnsBothIdsAndCompanySummaries() {
        InternalCompanyController controller = new InternalCompanyController(store, "internal-secret");

        InternalCompanyController.OwnedCompaniesResponse response =
                controller.getOwnedCompanies(ownerId, "internal-secret");

        assertThat(response.companyIds()).containsExactly(companyId);
        assertThat(response.companies()).singleElement().satisfies(summary -> {
            assertThat(summary.id()).isEqualTo(companyId);
            assertThat(summary.name()).isEqualTo("TalentAI Corp");
            assertThat(summary.status()).isEqualTo("ACTIVE");
            assertThat(summary.verificationStatus()).isEqualTo("VERIFIED");
        });
    }

    @Test
    void outboxLifecycleEventsIncludeVerificationStatus() throws Exception {
        List<Object[]> capturedArgs = new ArrayList<>();
        JdbcTemplate jdbc = new JdbcTemplate() {
            @Override
            public int update(String sql, Object... args) {
                capturedArgs.add(args);
                return 1;
            }
        };
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        CompanyEventOutbox outbox = new CompanyEventOutbox(jdbc, mapper);

        Company company = new Company();
        company.setId(companyId);
        company.setUserId(ownerId);
        company.setStatus(CompanyStatus.SUSPENDED);
        company.setVerificationStatus(VerificationStatus.VERIFIED);
        outbox.recordSuspension(company);

        company.setStatus(CompanyStatus.ACTIVE);
        company.setVerificationStatus(VerificationStatus.PENDING);
        outbox.recordRestoration(company);

        assertThat(capturedArgs).hasSize(2);

        JsonNode suspendEvent = mapper.readTree((String) capturedArgs.get(0)[3]);
        assertThat(suspendEvent.path("event_type").asText()).isEqualTo("company.suspended");
        assertThat(suspendEvent.path("payload").path("company_id").asText()).isEqualTo(companyId.toString());
        assertThat(suspendEvent.path("payload").path("user_id").asText()).isEqualTo(ownerId.toString());
        assertThat(suspendEvent.path("payload").path("status").asText()).isEqualTo("SUSPENDED");
        assertThat(suspendEvent.path("payload").path("verification_status").asText()).isEqualTo("VERIFIED");

        JsonNode restoreEvent = mapper.readTree((String) capturedArgs.get(1)[3]);
        assertThat(restoreEvent.path("event_type").asText()).isEqualTo("company.restored");
        assertThat(restoreEvent.path("payload").path("status").asText()).isEqualTo("ACTIVE");
        assertThat(restoreEvent.path("payload").path("verification_status").asText()).isEqualTo("PENDING");
    }

    static class StubIndustryRepository implements IndustryRepository {
        @Override public Optional<Industry> findById(Long id) { return Optional.empty(); }
        @Override public List<Industry> findAll(List<String> order) { return List.of(); }
        @Override public Industry save(Industry industry) { return industry; }
        @Override public void delete(Industry industry) {}
        @Override public boolean existsByNameIgnoreCase(String name) { return false; }
        @Override public boolean existsByNameIgnoreCaseAndIdNot(String name, Long id) { return false; }
    }

    static class StubLocationRepository implements LocationRepository {
        @Override public Optional<Location> findById(Long id) { return Optional.empty(); }
        @Override public List<Location> findAll(List<String> order) { return List.of(); }
    }

    static class InMemoryCompanyStore implements CompanyCommandStore {
        final Map<UUID, Company> byId = new HashMap<>();

        @Override
        public Optional<Company> findByUserId(UUID userId) {
            return byId.values().stream().filter(c -> userId.equals(c.getUserId())).findFirst();
        }

        @Override
        public Optional<Company> findById(UUID id) {
            return Optional.ofNullable(byId.get(id));
        }

        @Override
        public Company saveAndFlush(Company company) {
            if (company.getId() == null) {
                company.setId(UUID.randomUUID());
            }
            byId.put(company.getId(), company);
            return company;
        }

        @Override
        public boolean existsByTaxCodeAndIdNot(String taxCode, UUID id) {
            return false;
        }

        @Override
        public boolean existsByTaxCode(String taxCode) {
            return false;
        }

        @Override
        public long countByIndustryId(Long id) {
            return 0;
        }

        @Override
        public boolean existsByIndustryId(Long id) {
            return false;
        }
    }

    static class InMemoryCompanyQueries implements CompanyQueries {
        private final InMemoryCompanyStore store;

        InMemoryCompanyQueries(InMemoryCompanyStore store) {
            this.store = store;
        }

        @Override
        public Optional<CompanyResponse> findById(UUID id) {
            return store.findById(id).map(c -> CompanyResponseMapper.from(c, 0));
        }

        @Override
        public Optional<CompanyResponse> findByOwner(UUID userId) {
            return store.findByUserId(userId).map(c -> CompanyResponseMapper.from(c, 0));
        }

        @Override
        public PageResult<CompanyResponse> list(VerificationStatus status, PageQuery page) {
            List<CompanyResponse> items = store.byId.values().stream()
                    .map(c -> CompanyResponseMapper.from(c, 0))
                    .toList();
            return new PageResult<>(items, items.size(), page);
        }

        @Override
        public Optional<AdminCompanyResponse> findAdminById(UUID id) {
            return store.findById(id)
                    .map(c -> AdminCompanyResponse.from(CompanyResponseMapper.from(c, 0), c.getUserId()));
        }

        @Override
        public PageResult<AdminCompanyResponse> listAdmin(
                VerificationStatus verificationStatus,
                CompanyStatus status,
                UUID ownerUserId,
                String q,
                PageQuery page) {
            List<AdminCompanyResponse> items = store.byId.values().stream()
                    .filter(c -> verificationStatus == null || c.getVerificationStatus() == verificationStatus)
                    .filter(c -> status == null || c.getStatus() == status)
                    .filter(c -> ownerUserId == null || ownerUserId.equals(c.getUserId()))
                    .map(c -> AdminCompanyResponse.from(CompanyResponseMapper.from(c, 0), c.getUserId()))
                    .toList();
            return new PageResult<>(items, items.size(), page);
        }

        @Override
        public PageResult<CompanySearchResponse> search(CompanySearchRequest request, PageQuery page) {
            return new PageResult<>(List.of(), 0, page);
        }
    }

    static class RecordingEvents implements CompanyEvents {
        final List<String> recorded = new ArrayList<>();

        @Override
        public void recordVerification(Company company) {}

        @Override
        public void recordIndustryDeleted(Long industryId) {}

        @Override
        public void recordSuspension(Company company) {
            recorded.add("SUSPEND:" + company.getId());
        }

        @Override
        public void recordRestoration(Company company) {
            recorded.add("RESTORE:" + company.getId());
        }
    }

    static class RecordingAuditLogWriter implements AuditLogWriter {
        final List<String> actions = new ArrayList<>();

        @Override
        public void record(UUID actorId, String actorRole, String action, String resourceType,
                           String resourceId, String description, Object oldValue, Object newValue,
                           RequestContext context) {
            actions.add(action);
        }
    }
}
