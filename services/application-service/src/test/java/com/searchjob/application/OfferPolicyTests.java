package com.searchjob.application;

import com.searchjob.application.domain.*;
import com.searchjob.application.usecase.boundary.UpdateApplicationStatus;
import com.searchjob.application.usecase.gateway.*;
import com.searchjob.application.usecase.interactor.UpdateApplicationStatusInteractor;
import com.searchjob.application.usecase.model.Commands;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class OfferPolicyTests {
    final UUID id = UUID.randomUUID(), company = UUID.randomUUID(), actor = UUID.randomUUID(), correlation = UUID.randomUUID();
    final ApplicationCommandStore applications = mock(ApplicationCommandStore.class);
    final ProfileGateway profiles = mock(ProfileGateway.class);
    final ApplicationAuditGateway audit = mock(ApplicationAuditGateway.class);
    final InterviewStore interviews = mock(InterviewStore.class);
    final UnitOfWork transactions = mock(UnitOfWork.class);
    final JobApplication application = new JobApplication();
    final UpdateApplicationStatusInteractor useCase;

    OfferPolicyTests() {
        application.setId(id); application.setCompanyId(company); application.setVersion(2L);
        application.setStatus(ApplicationStatus.interview_scheduled);
        when(profiles.ownCompany("token")).thenReturn(company);
        when(applications.findById(id)).thenReturn(Optional.of(application));
        when(transactions.execute(any())).thenAnswer(call -> ((Supplier<?>) call.getArgument(0)).get());
        useCase = new UpdateApplicationStatusInteractor(applications, profiles, audit,
                Clock.fixed(Instant.parse("2026-12-11T12:00:00Z"), ZoneOffset.UTC), transactions, interviews);
    }
    void update(Commands.UpdateStatus command) {
        useCase.execute(new UpdateApplicationStatus.Input(id, actor, "token", command, correlation), data -> data);
    }
    @Test void normalOfferRequiresPassedCompletedInterview() {
        var error = assertThrows(ApplicationException.class,
                () -> update(new Commands.UpdateStatus(ApplicationStatus.offered, 2L, "Offer")));
        assertEquals("INTERVIEW_PASS_REQUIRED", error.code());
        verify(applications, never()).saveAndFlush(any()); verifyNoInteractions(audit);
    }
    @Test void passedInterviewAllowsNormalOfferAndRecordsAudit() {
        when(interviews.hasCompletedPassed(id)).thenReturn(true);
        update(new Commands.UpdateStatus(ApplicationStatus.offered, 2L, "Offer"));
        assertEquals(ApplicationStatus.offered, application.getStatus());
        verify(applications).saveAndFlush(application);
        verify(audit).record(application, "interview_scheduled", actor, "Offer", correlation, "application.status_changed");
    }
    @Test void directOfferNeedsBothConfirmationAndNonblankReason() {
        for (var command : List.of(
                new Commands.UpdateStatus(ApplicationStatus.offered, 2L, null, true, "  "),
                new Commands.UpdateStatus(ApplicationStatus.offered, 2L, null, false, "External interview"),
                new Commands.UpdateStatus(ApplicationStatus.hired, 2L, null, true, "External interview"))) {
            assertEquals("DIRECT_HIRE_CONFIRMATION_REQUIRED", assertThrows(ApplicationException.class, () -> update(command)).code());
        }
        verify(applications, never()).saveAndFlush(any()); verifyNoInteractions(audit);
    }
    @Test void directOfferRecordsReasonAndDoesNotCreateAnInterviewOrMarkHired() {
        for (var status : List.of(ApplicationStatus.submitted, ApplicationStatus.reviewing, ApplicationStatus.shortlisted, ApplicationStatus.interview_scheduled)) {
            application.setStatus(status);
            update(new Commands.UpdateStatus(ApplicationStatus.offered, 2L, null, true, " External interview "));
            assertEquals(ApplicationStatus.offered, application.getStatus());
            verify(audit).record(application, status.name(), actor, "[DIRECT_HIRE_CONFIRMED] External interview", correlation, "application.status_changed");
        }
        verifyNoInteractions(interviews);
    }
    @Test void directOfferCannotReopenClosedOrAlreadyOfferedApplications() {
        for (var status : List.of(ApplicationStatus.hired, ApplicationStatus.rejected, ApplicationStatus.withdrawn, ApplicationStatus.offered)) {
            application.setStatus(status);
            assertEquals("INVALID_TRANSITION", assertThrows(ApplicationException.class,
                    () -> update(new Commands.UpdateStatus(ApplicationStatus.offered, 2L, null, true, "External interview"))).code());
            assertEquals(status, application.getStatus());
        }
        verify(applications, never()).saveAndFlush(any()); verifyNoInteractions(audit);
    }
    @Test void staleVersionAndWrongCompanyCannotBypassChecks() {
        assertEquals("STALE_VERSION", assertThrows(ApplicationException.class,
                () -> update(new Commands.UpdateStatus(ApplicationStatus.offered, 1L, null, true, "External interview"))).code());
        application.setCompanyId(UUID.randomUUID());
        assertEquals("APPLICATION_NOT_FOUND", assertThrows(ApplicationException.class,
                () -> update(new Commands.UpdateStatus(ApplicationStatus.offered, 2L, null, true, "External interview"))).code());
        verify(applications, never()).saveAndFlush(any()); verifyNoInteractions(audit);
    }
}
