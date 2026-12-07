package com.searchjob.jobpostingservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.searchjob.jobpostingservice.application.command.JobPostCreationRequest;
import com.searchjob.jobpostingservice.application.exception.JobException;
import com.searchjob.jobpostingservice.application.port.AdministrativeLocationRepository;
import com.searchjob.jobpostingservice.application.port.CompanyPort;
import com.searchjob.jobpostingservice.application.port.CompanyVisibilityPort;
import com.searchjob.jobpostingservice.application.port.JobCategoryRepository;
import com.searchjob.jobpostingservice.application.port.JobCommandStore;
import com.searchjob.jobpostingservice.application.port.SkillRepository;
import com.searchjob.jobpostingservice.application.port.UserVisibilityPort;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.application.service.JobLocationService;
import com.searchjob.jobpostingservice.application.service.JobPostService;
import com.searchjob.jobpostingservice.domain.model.AdministrativeLocation;
import com.searchjob.jobpostingservice.domain.model.JobCategory;
import com.searchjob.jobpostingservice.domain.model.JobPost;
import com.searchjob.jobpostingservice.domain.model.Skill;
import com.searchjob.jobpostingservice.infrastructure.messaging.CompanyAndUserEventsConsumer;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
                clock,
                new JobLocationService(new StubLocationRepo()));
    }

    @Test
    void consumerUpdatesCompanyAndUserVisibilityFromEvents() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        consumer.consumeCompanyEvent("""
                {"event_type":"company.suspended","timestamp":"2026-11-30T10:00:00Z","payload":{"company_id":"%s"}}
                """.formatted(companyId));
        assertThat(companyVisibility.statusByCompany.get(companyId)).isEqualTo("SUSPENDED");

        consumer.consumeCompanyEvent("""
                {"event_type":"company.restored","timestamp":"2026-11-30T10:05:00Z","payload":{"company_id":"%s"}}
                """.formatted(companyId));
        assertThat(companyVisibility.statusByCompany.get(companyId)).isEqualTo("ACTIVE");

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

        @Override
        public void record(UUID companyId, boolean eligible, Instant observedAt) {}

        @Override
        public void recordStatus(UUID companyId, String companyStatus, Instant observedAt) {
            statusByCompany.put(companyId, companyStatus);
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
