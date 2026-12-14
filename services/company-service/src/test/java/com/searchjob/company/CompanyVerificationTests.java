package com.searchjob.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.searchjob.company.application.dto.response.CompanyResponse;
import com.searchjob.company.application.model.RequestContext;
import com.searchjob.company.application.model.UploadFile;
import com.searchjob.company.application.port.out.CompanyCommandStore;
import com.searchjob.company.application.port.out.CompanyDocumentRepository;
import com.searchjob.company.application.port.out.CompanyEvents;
import com.searchjob.company.application.port.out.IndustryRepository;
import com.searchjob.company.application.port.out.LocationRepository;
import com.searchjob.company.application.service.CompanyDocumentService;
import com.searchjob.company.application.service.CompanyService;
import com.searchjob.company.domain.exception.CompanyException;
import com.searchjob.company.domain.exception.FailureType;
import com.searchjob.company.domain.model.Company;
import com.searchjob.company.domain.model.CompanyDocument;
import com.searchjob.company.domain.model.CompanyDocumentType;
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

class CompanyVerificationTests {

    private static final RequestContext CTX = new RequestContext("127.0.0.1", "JUnit");

    private TrackingCompanyStore store;
    private RecordingEvents events;
    private CompanyService companyService;
    private CompanyDocumentService documentService;
    private UUID ownerId;
    private UUID companyId;

    @BeforeEach
    void setUp() {
        store = new TrackingCompanyStore();
        events = new RecordingEvents();
        companyService = new CompanyService(store, new StubIndustryRepository(), new StubLocationRepository(), events);
        documentService = new CompanyDocumentService(
                store,
                new InMemoryDocumentRepository(),
                (actorId, actorRole, action, resourceType, resourceId, description, oldValue, newValue, context) -> {},
                (file, id) -> "https://cdn.example.com/" + id + "/" + file.getOriginalFilename());

        ownerId = UUID.randomUUID();
        companyId = UUID.randomUUID();
        Company company = new Company();
        company.setId(companyId);
        company.setUserId(ownerId);
        company.setName("Acme Tech");
        company.setDescription("Software");
        company.setTaxCode("0109998888");
        company.setStatus(CompanyStatus.ACTIVE);
        company.setVerificationStatus(VerificationStatus.UNVERIFIED);
        store.saveAndFlush(company);
        store.resetCounters();
    }

    @Test
    void should_verify_from_unverified_and_be_idempotent_without_duplicate_events() {
        CompanyResponse verified = companyService.decideVerification(companyId, VerificationStatus.VERIFIED);

        assertThat(verified.verificationStatus()).isEqualTo(VerificationStatus.VERIFIED);
        assertThat(store.forUpdateCalls).isEqualTo(1);
        assertThat(store.saveCalls).isEqualTo(1);
        assertThat(events.verifications).containsExactly(VerificationStatus.VERIFIED);

        CompanyResponse repeated = companyService.decideVerification(companyId, VerificationStatus.VERIFIED);

        assertThat(repeated.verificationStatus()).isEqualTo(VerificationStatus.VERIFIED);
        assertThat(store.forUpdateCalls).isEqualTo(2);
        assertThat(store.saveCalls).isEqualTo(1);
        assertThat(events.verifications).containsExactly(VerificationStatus.VERIFIED);
    }

    @Test
    void should_allow_admin_to_reject_and_reverify_company() {
        CompanyResponse rejected = companyService.decideVerification(companyId, VerificationStatus.REJECTED);
        assertThat(rejected.verificationStatus()).isEqualTo(VerificationStatus.REJECTED);

        CompanyResponse verified = companyService.decideVerification(companyId, VerificationStatus.VERIFIED);
        assertThat(verified.verificationStatus()).isEqualTo(VerificationStatus.VERIFIED);
        assertThat(events.verifications)
                .containsExactly(VerificationStatus.REJECTED, VerificationStatus.VERIFIED);
    }

    @Test
    void should_reject_verification_when_company_is_suspended() {
        Company company = store.findById(companyId).orElseThrow();
        company.setStatus(CompanyStatus.SUSPENDED);

        assertThatThrownBy(() -> companyService.decideVerification(companyId, VerificationStatus.VERIFIED))
                .isInstanceOf(CompanyException.class)
                .satisfies(ex -> {
                    CompanyException ce = (CompanyException) ex;
                    assertThat(ce.getStatus()).isEqualTo(FailureType.CONFLICT);
                    assertThat(ce.getCode()).isEqualTo("COMPANY_SUSPENDED");
                });
        assertThat(events.verifications).isEmpty();
    }

    @Test
    void should_move_unverified_or_rejected_company_to_pending_when_uploading_document() {
        UploadFile pdf = new UploadFile() {
            private final byte[] bytes = new byte[] {1, 2, 3};
            @Override public boolean isEmpty() { return false; }
            @Override public long getSize() { return bytes.length; }
            @Override public String getContentType() { return "application/pdf"; }
            @Override public String getOriginalFilename() { return "license.pdf"; }
            @Override public byte[] getBytes() { return bytes; }
        };

        documentService.uploadDocument(ownerId, CompanyDocumentType.BUSINESS_REGISTRATION, pdf, CTX);
        assertThat(store.findById(companyId).orElseThrow().getVerificationStatus())
                .isEqualTo(VerificationStatus.PENDING);

        // Once verified, uploading an extra document must not downgrade verification status.
        companyService.decideVerification(companyId, VerificationStatus.VERIFIED);
        documentService.uploadDocument(ownerId, CompanyDocumentType.TAX_REGISTRATION, pdf, CTX);
        assertThat(store.findById(companyId).orElseThrow().getVerificationStatus())
                .isEqualTo(VerificationStatus.VERIFIED);

        // If rejected, uploading a new document resubmits to PENDING automatically.
        companyService.decideVerification(companyId, VerificationStatus.REJECTED);
        documentService.uploadDocument(ownerId, CompanyDocumentType.OPERATION_LICENSE, pdf, CTX);
        assertThat(store.findById(companyId).orElseThrow().getVerificationStatus())
                .isEqualTo(VerificationStatus.PENDING);
    }

    static class TrackingCompanyStore implements CompanyCommandStore {
        final Map<UUID, Company> byId = new HashMap<>();
        int forUpdateCalls;
        int saveCalls;

        void resetCounters() {
            forUpdateCalls = 0;
            saveCalls = 0;
        }

        @Override
        public Optional<Company> findByUserId(UUID userId) {
            return byId.values().stream().filter(c -> userId.equals(c.getUserId())).findFirst();
        }

        @Override
        public Optional<Company> findById(UUID id) {
            return Optional.ofNullable(byId.get(id));
        }

        @Override
        public Optional<Company> findByIdForUpdate(UUID id) {
            forUpdateCalls++;
            return findById(id);
        }

        @Override
        public Company saveAndFlush(Company company) {
            saveCalls++;
            if (company.getId() == null) {
                company.setId(UUID.randomUUID());
            }
            byId.put(company.getId(), company);
            return company;
        }

        @Override public boolean existsByTaxCodeAndIdNot(String taxCode, UUID id) { return false; }
        @Override public boolean existsByTaxCode(String taxCode) { return false; }
        @Override public long countByIndustryId(Long id) { return 0; }
        @Override public boolean existsByIndustryId(Long id) { return false; }
    }

    static class InMemoryDocumentRepository implements CompanyDocumentRepository {
        final Map<UUID, CompanyDocument> byId = new HashMap<>();

        @Override
        public List<CompanyDocument> findByCompanyIdOrderByUploadedAtDesc(UUID companyId) {
            return byId.values().stream()
                    .filter(d -> d.getCompany() != null && companyId.equals(d.getCompany().getId()))
                    .toList();
        }

        @Override
        public Optional<CompanyDocument> findByIdAndCompanyId(UUID id, UUID companyId) {
            return Optional.ofNullable(byId.get(id))
                    .filter(d -> d.getCompany() != null && companyId.equals(d.getCompany().getId()));
        }

        @Override
        public Optional<CompanyDocument> findById(UUID id) {
            return Optional.ofNullable(byId.get(id));
        }

        @Override
        public CompanyDocument save(CompanyDocument document) {
            if (document.getId() == null) {
                document.setId(UUID.randomUUID());
            }
            byId.put(document.getId(), document);
            return document;
        }

        @Override
        public void delete(CompanyDocument document) {
            byId.remove(document.getId());
        }
    }

    static class RecordingEvents implements CompanyEvents {
        final List<VerificationStatus> verifications = new ArrayList<>();

        @Override
        public void recordVerification(Company company) {
            verifications.add(company.getVerificationStatus());
        }

        @Override public void recordIndustryDeleted(Long industryId) {}
        @Override public void recordSuspension(Company company) {}
        @Override public void recordRestoration(Company company) {}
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
}
