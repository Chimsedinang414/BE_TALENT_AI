package com.searchjob.application.domain;

import org.junit.jupiter.api.*;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class InterviewTests {
    static final Instant NOW = Instant.parse("2026-12-11T05:00:00Z");
    JobApplication app;
    Interview.Details details;
    @BeforeEach void setup() {
        app = new JobApplication(); app.setId(UUID.randomUUID()); app.setApplicantId(UUID.randomUUID());
        app.setJobId(UUID.randomUUID()); app.setCompanyId(UUID.randomUUID()); app.setStatus(ApplicationStatus.shortlisted);
        app.setApplicantSnapshot(Map.of("email", "candidate@example.test", "fullName", "Candidate")); app.setJobSnapshot(Map.of("title", "Accountant"));
        details = new Interview.Details("Round 1", NOW.plusSeconds(3600), NOW.plusSeconds(7200), null, Interview.Mode.online, null, "https://meet.example.test/room", List.of("HR"), "Prepare CV");
    }
    Interview draft() { return Interview.draft(app, UUID.randomUUID(), details, NOW); }
    @Test void draftDoesNotAdvanceApplicationAndFirstInvitationHasRevisionOne() {
        var draft = draft(); assertEquals(Interview.InvitationStatus.draft, draft.invitationStatus());
        assertEquals(0, draft.invitationRevision()); assertEquals(ApplicationStatus.shortlisted, app.getStatus());
        assertEquals(1, draft.invite(NOW).invitationRevision());
    }
    @Test void reschedulingRequiresANewResponseAndPreservesPreviousImmutableValue() {
        var accepted = draft().invite(NOW).respond(Interview.InvitationStatus.accepted, null, 1, NOW);
        var changed = accepted.reschedule(new Interview.Details("Round 1", NOW.plusSeconds(10800), NOW.plusSeconds(14400), null, Interview.Mode.offline, "Office", null, List.of(), null), NOW);
        assertEquals(Interview.InvitationStatus.pending, changed.invitationStatus()); assertEquals(2, changed.invitationRevision());
        assertEquals(Interview.InvitationStatus.accepted, accepted.invitationStatus()); assertNull(changed.details().meetingUrl());
        var stale = assertThrows(ApplicationException.class, () -> changed.respond(Interview.InvitationStatus.accepted, null, 1, NOW));
        assertEquals("STALE_INVITATION", stale.code());
    }
    @Test void editingDraftDoesNotPublishItAndMessageEditKeepsAcceptance() {
        var d = new Interview.Details(details.round(), details.startTime(), details.endTime(), details.timezone(), details.mode(), null, details.meetingUrl(), List.of("HR"), "New message");
        assertEquals(Interview.InvitationStatus.draft, draft().reschedule(d, NOW).invitationStatus());
        var accepted = draft().invite(NOW).respond(Interview.InvitationStatus.accepted, null, 1, NOW);
        assertEquals(Interview.InvitationStatus.accepted, accepted.reschedule(d, NOW).invitationStatus());
        assertThrows(ApplicationException.class, () -> accepted.invite(NOW));
    }
    @Test void declinedAndCancelledAppointmentsDoNotRejectApplication() {
        var sent = draft().invite(NOW);
        assertEquals(Interview.InvitationStatus.declined, sent.respond(Interview.InvitationStatus.declined, "Busy", 1, NOW).invitationStatus());
        assertEquals(Interview.Status.cancelled, sent.cancel("Recruiter unavailable", NOW).status());
        assertEquals(ApplicationStatus.shortlisted, app.getStatus());
        assertThrows(ApplicationException.class, () -> sent.cancel(" ", NOW));
        assertThrows(ApplicationException.class, () -> sent.cancel("Reason", NOW).respond(Interview.InvitationStatus.accepted, null, 1, NOW));
    }
    @Test void resultsRequireAcceptanceAndExplicitSubmissionAfterEnd() {
        var sent = draft().invite(NOW);
        assertThrows(ApplicationException.class, () -> sent.recordResult(Interview.Result.passed, null, details.endTime()));
        var accepted = sent.respond(Interview.InvitationStatus.accepted, null, 1, NOW);
        assertThrows(ApplicationException.class, () -> accepted.recordResult(Interview.Result.failed, null, NOW));
        assertEquals(Interview.Status.scheduled, accepted.status());
        var completed = accepted.recordResult(Interview.Result.need_more, "Internal", details.endTime());
        assertEquals(Interview.Status.completed, completed.status()); assertEquals("Internal", completed.resultNote());
        assertEquals(ApplicationStatus.shortlisted, app.getStatus());
    }
    @Test void invalidTimeModeUrlTimezoneAndInactiveApplicationsAreRejected() {
        assertThrows(ApplicationException.class, () -> new Interview.Details(null, NOW, NOW, null, Interview.Mode.offline, "Office", null, null, null));
        assertThrows(ApplicationException.class, () -> new Interview.Details(null, NOW, NOW.plusSeconds(60), null, Interview.Mode.online, null, "javascript:alert(1)", null, null));
        assertThrows(ApplicationException.class, () -> new Interview.Details(null, NOW, NOW.plusSeconds(60), "fake/zone", Interview.Mode.offline, "Office", null, null, null));
        for (var status : List.of(ApplicationStatus.submitted, ApplicationStatus.reviewing, ApplicationStatus.withdrawn, ApplicationStatus.rejected, ApplicationStatus.hired)) {
            app.setStatus(status); assertThrows(ApplicationException.class, this::draft);
        }
    }
    @Test void expiredAndRepeatedResponsesAreRejected() {
        var sent = draft().invite(NOW);
        assertThrows(ApplicationException.class, () -> sent.respond(Interview.InvitationStatus.accepted, null, 1, details.startTime()));
        var accepted = sent.respond(Interview.InvitationStatus.accepted, null, 1, NOW);
        assertEquals("INTERVIEW_ALREADY_RESPONDED", assertThrows(ApplicationException.class, () -> accepted.respond(Interview.InvitationStatus.declined, "Changed mind", 1, NOW)).code());
        assertEquals("STALE_VERSION", assertThrows(ApplicationException.class, () -> accepted.requireVersion(0)).code());
    }
}
