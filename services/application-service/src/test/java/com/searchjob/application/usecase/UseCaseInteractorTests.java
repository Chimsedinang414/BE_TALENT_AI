package com.searchjob.application.usecase;

import com.searchjob.application.domain.*;
import com.searchjob.application.usecase.boundary.*;
import com.searchjob.application.usecase.gateway.*;
import com.searchjob.application.usecase.interactor.*;
import com.searchjob.application.usecase.model.*;
import com.searchjob.application.usecase.model.Commands.*;
import com.searchjob.application.usecase.model.UseCaseResults.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class UseCaseInteractorTests {
    private final UUID user = UUID.randomUUID(), job = UUID.randomUUID(), company = UUID.randomUUID();
    private final UUID id = UUID.randomUUID(), correlation = UUID.randomUUID();
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-28T00:00:00Z"), ZoneOffset.UTC);
    private final ApplicationQueries queries = mock(ApplicationQueries.class);
    private final ApplicationCommandStore store = mock(ApplicationCommandStore.class);
    private final ApplicationAuditGateway audit = mock(ApplicationAuditGateway.class);

    private JobApplication application(ApplicationStatus status) {
        var app = new JobApplication();
        app.setId(id); app.setApplicantId(user); app.setJobId(job); app.setCompanyId(company);
        app.setStatus(status); app.setVersion(3L);
        app.setApplicantSnapshot(Map.of("fullName", "Candidate")); app.setJobSnapshot(Map.of());
        return app;
    }

    @Test void withdrawalPresentsOnlyAfterTransactionAndAuditComplete() {
        var app = application(ApplicationStatus.reviewing);
        when(store.findById(id)).thenReturn(Optional.of(app));
        when(store.saveAndFlush(app)).thenAnswer(invocation -> { app.setVersion(4L); return app; });
        var transaction = new TestUnitOfWork();
        var useCase = new WithdrawApplicationInteractor(store, audit, clock, transaction);
        ApplicationData result = useCase.execute(new WithdrawApplication.Input(id, user, new Withdraw(3L, "reason"), correlation), output -> {
            assertTrue(transaction.committed);
            verify(audit).record(app, "reviewing", user, "reason", correlation, "application.withdrawn");
            return output;
        });
        assertEquals(ApplicationStatus.withdrawn, result.status());
        assertEquals(4L, result.version());
        var order = inOrder(store, audit);
        order.verify(store).saveAndFlush(app);
        order.verify(audit).record(app, "reviewing", user, "reason", correlation, "application.withdrawn");
    }

    @Test void staleVersionDoesNotWriteAuditOrCallThePresenter() {
        var app = application(ApplicationStatus.reviewing);
        when(store.findById(id)).thenReturn(Optional.of(app));
        var useCase = new WithdrawApplicationInteractor(store, audit, clock, new TestUnitOfWork());
        var failure = assertThrows(ApplicationException.class, () -> useCase.execute(
                new WithdrawApplication.Input(id, user, new Withdraw(2L, null), correlation), output -> fail("Must not present a failed operation")));
        assertEquals(ApplicationException.Kind.CONFLICT, failure.kind());
        assertEquals("STALE_VERSION", failure.code());
        verify(store, never()).saveAndFlush(any());
        verifyNoInteractions(audit);
    }

    @Test void detailPolicyRejectsAnUnrelatedCandidateBeforePresentation() {
        var app = application(ApplicationStatus.submitted);
        when(store.findById(id)).thenReturn(Optional.of(app));
        var profiles = mock(ProfileGateway.class);
        when(queries.findById(id)).thenReturn(Optional.of(new ApplicationReadModel(ApplicationData.from(app), new ResumeReference("key"))));
        var useCase = new GetApplicationDetailInteractor(new ApplicationAccessPolicy(queries, profiles));
        var failure = assertThrows(ApplicationException.class, () -> useCase.execute(
                new GetApplicationDetail.Input(id, new Actor(UUID.randomUUID(), true, false), "token"),
                output -> fail("Must not expose another candidate's application")));
        assertEquals("APPLICATION_NOT_FOUND", failure.code());
        verifyNoInteractions(profiles);
    }

    @Test void submitFailureRunsRegisteredRollbackCleanupWithoutPresenting() {
        var jobs = mock(JobGateway.class);
        var profiles = mock(ProfileGateway.class);
        var storage = mock(ResumeSnapshotGateway.class);
        var resumeId = UUID.randomUUID();
        var resume = new Resume(resumeId, user, "url", "CLOUDINARY", "source", "cv.pdf", "application/pdf", 100L, 1);
        when(jobs.status(job)).thenReturn(new JobGateway.JobStatus(job.toString(), company.toString(), true));
        when(jobs.snapshot(job)).thenReturn(new JobGateway.JobSnapshot(job.toString(), company.toString(), "Developer", "Company", "City", "full_time", "junior", List.of("Java"), clock.instant().toString()));
        when(profiles.applicationSnapshot(resumeId, user, "token"))
                .thenReturn(new ProfileGateway.ApplicationProfile(resume, Map.of("fullName", "Candidate")));
        when(storage.copy(any(), eq(user), eq(resume))).thenReturn("copied-cv");
        when(store.saveAndFlush(any())).thenAnswer(invocation -> {
            JobApplication app = invocation.getArgument(0); app.setVersion(0L); return app;
        });
        doThrow(new IllegalStateException("Outbox failed")).when(audit).record(any(), isNull(), eq(user), isNull(), eq(correlation), eq("application.created"));
        var useCase = new SubmitApplicationInteractor(store, jobs, profiles, storage, audit, clock, new TestUnitOfWork());
        assertThrows(IllegalStateException.class, () -> useCase.execute(
                new SubmitApplication.Input(user, "token", new Submit(job, resumeId, null), correlation),
                output -> fail("A rolled-back application must not be presented")));
        verify(storage, times(1)).discard("copied-cv");
    }

    @Test void submitRoutesEventToJobCreatorWithoutExposingIdentityInPublicSnapshot() {
        var recruiter = UUID.randomUUID();
        var jobs = mock(JobGateway.class);
        var profiles = mock(ProfileGateway.class);
        var storage = mock(ResumeSnapshotGateway.class);
        var resumeId = UUID.randomUUID();
        var resume = new Resume(resumeId, user, "url", "CLOUDINARY", "source", "cv.pdf", "application/pdf", 100L, 1);
        when(jobs.status(job)).thenReturn(new JobGateway.JobStatus(job.toString(), company.toString(), true, recruiter.toString()));
        when(jobs.snapshot(job)).thenReturn(new JobGateway.JobSnapshot(job.toString(), company.toString(), "Developer",
                "Company", "City", "full_time", "junior", List.of("Java"), clock.instant().toString()));
        when(profiles.applicationSnapshot(resumeId, user, "token"))
                .thenReturn(new ProfileGateway.ApplicationProfile(resume, Map.of("fullName", "An", "email", "an@example.test")));
        when(storage.copy(any(), eq(user), eq(resume))).thenReturn("copied-cv");
        when(store.saveAndFlush(any())).thenAnswer(invocation -> {
            JobApplication app = invocation.getArgument(0);
            app.setVersion(0L);
            return app;
        });
        var jdbc = mock(org.springframework.jdbc.core.JdbcTemplate.class);
        var mapper = new tools.jackson.databind.ObjectMapper();
        var outbox = new com.searchjob.application.infrastructure.persistence.ApplicationAudit(jdbc, mapper);
        var submit = new SubmitApplicationInteractor(store, jobs, profiles, storage, outbox, clock, new TestUnitOfWork());
        var response = submit.execute(new SubmitApplication.Input(user, "token", new Submit(job, resumeId, null), correlation),
                result -> result);
        assertFalse(response.jobSnapshot().containsValue(recruiter.toString()));
        var json = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(jdbc).update(startsWith("INSERT INTO application.outbox"), eq(response.id().toString()),
                eq("application.created"), json.capture());
        var payload = mapper.readTree(json.getValue()).path("payload");
        assertEquals(recruiter.toString(), payload.path("recruiter_id").asString());
        assertEquals("An", payload.path("applicant_name").asString());
        assertEquals(user.toString(), payload.path("applicant_id").asString());
        assertFalse(payload.has("recruiter_email"));
        verify(jobs, times(2)).status(job);
    }

    private static final class TestUnitOfWork implements UnitOfWork {
        private Runnable rollback;
        private boolean committed;
        public <T> T execute(Supplier<T> operation) {
            try {
                T result = operation.get();
                committed = true;
                return result;
            } catch (RuntimeException failure) {
                if (rollback != null) rollback.run();
                throw failure;
            }
        }
        public void afterCompletion(Runnable rollback, Runnable unknown) { this.rollback = rollback; }
    }
}
