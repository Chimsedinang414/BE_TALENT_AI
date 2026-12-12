package com.searchjob.application.domain;

import java.net.URI;
import java.time.*;
import java.util.*;
import static com.searchjob.application.domain.ApplicationException.Kind.*;

/** One appointment for one application. Responses belong to a particular invitation revision. */
public record Interview(UUID id, UUID applicationId, UUID jobId, UUID companyId, UUID applicantId,
        UUID recruiterId, String applicantEmail, String jobTitle, String companyName, String candidateName, Details details,
        InvitationStatus invitationStatus, Status status, long invitationRevision, String declineReason,
        String cancelReason, Result result, String resultNote, Instant createdAt, Instant updatedAt, long version) {
    public enum Mode { online, offline }
    public enum InvitationStatus { draft, pending, accepted, declined }
    public enum Status { scheduled, cancelled, completed }
    public enum Result { passed, failed, need_more }

    public record Details(String round, Instant startTime, Instant endTime, String timezone, Mode mode,
            String location, String meetingUrl, List<String> interviewers, String message) {
        public Details {
            round = clean(round); location = clean(location); meetingUrl = clean(meetingUrl); message = clean(message);
            timezone = timezone == null ? "Asia/Ho_Chi_Minh" : timezone;
            interviewers = interviewers == null ? List.of() : List.copyOf(interviewers);
            if (startTime == null || endTime == null || !endTime.isAfter(startTime) || mode == null)
                throw invalid("Start must precede end, and mode is required");
            try { ZoneId.of(timezone); } catch (DateTimeException e) { throw invalid("Invalid timezone"); }
            if (round != null && round.length() > 200 || message != null && message.length() > 3000
                    || location != null && location.length() > 1000 || meetingUrl != null && meetingUrl.length() > 2000
                    || interviewers.size() > 30 || interviewers.stream().anyMatch(s -> s == null || s.isBlank() || s.length() > 200))
                throw invalid("Interview details exceed allowed limits");
            if (mode == Mode.online) {
                try {
                    var uri = URI.create(Objects.requireNonNull(meetingUrl));
                    if (!Set.of("http", "https").contains(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null)
                        throw invalid("A valid HTTP(S) meeting URL is required for online interviews");
                } catch (IllegalArgumentException | NullPointerException e) { throw invalid("A valid HTTP(S) meeting URL is required"); }
                location = null;
            } else {
                if (location == null) throw invalid("Location is required for offline interviews");
                meetingUrl = null;
            }
        }
        public boolean needsConfirmation(Details other) {
            return !startTime.equals(other.startTime) || !endTime.equals(other.endTime) || mode != other.mode
                    || !Objects.equals(location, other.location) || !Objects.equals(meetingUrl, other.meetingUrl)
                    || !timezone.equals(other.timezone) || !Objects.equals(round, other.round);
        }
    }

    public static Interview draft(JobApplication app, UUID recruiter, Details details, Instant now) {
        requireEligible(app);
        future(details, now);
        var snapshot = app.getApplicantSnapshot();
        var job = app.getJobSnapshot();
        return new Interview(UUID.randomUUID(), app.getId(), app.getJobId(), app.getCompanyId(), app.getApplicantId(),
                recruiter, text(snapshot, "email"), text(job, "title"), text(job, "companyName"), text(snapshot, "fullName"), details,
                InvitationStatus.draft, Status.scheduled, 0, null, null, null, null, now, now, 0);
    }

    public static void requireEligible(JobApplication app) {
        if (app.getStatus() != ApplicationStatus.shortlisted && app.getStatus() != ApplicationStatus.interview_scheduled)
            throw conflict("INVALID_APPLICATION_STATUS", "Application must be shortlisted or in the interview stage");
    }
    public void requireVersion(long expected) {
        if (version != expected) throw conflict("STALE_VERSION", "Interview changed; reload before retrying");
    }
    public Interview invite(Instant now) {
        active(); future(details, now);
        if (applicantEmail == null || applicantEmail.isBlank())
            throw conflict("CANDIDATE_EMAIL_MISSING", "The application's candidate email is missing; invitation cannot be emailed");
        if (invitationStatus != InvitationStatus.draft && invitationStatus != InvitationStatus.pending)
            throw conflict("INTERVIEW_ALREADY_RESPONDED", "Reschedule to request a new response");
        return copy(details, InvitationStatus.pending, status, invitationStatus == InvitationStatus.draft ? 1 : invitationRevision,
                null, cancelReason, result, resultNote, now);
    }
    public Interview reschedule(Details next, Instant now) {
        active(); future(next, now);
        if (details.equals(next)) return this;
        boolean reset = invitationStatus != InvitationStatus.draft && details.needsConfirmation(next);
        return copy(next, reset ? InvitationStatus.pending : invitationStatus, status,
                reset ? invitationRevision + 1 : invitationRevision, reset ? null : declineReason, cancelReason, result, resultNote, now);
    }
    public Interview respond(InvitationStatus response, String reason, long revision, Instant now) {
        active();
        if (invitationRevision != revision) throw conflict("STALE_INVITATION", "The invitation has been changed; reload it");
        if (invitationStatus != InvitationStatus.pending) throw conflict("INTERVIEW_ALREADY_RESPONDED", "Invitation is not awaiting a response");
        if (!details.startTime().isAfter(now)) throw conflict("INTERVIEW_RESPONSE_CLOSED", "The interview has already started");
        if (response != InvitationStatus.accepted && response != InvitationStatus.declined) throw invalid("Response must be accepted or declined");
        reason = clean(reason);
        if (reason != null && reason.length() > 500) throw invalid("Reason must not exceed 500 characters");
        return copy(details, response, status, invitationRevision, response == InvitationStatus.declined ? reason : null,
                cancelReason, result, resultNote, now);
    }
    public Interview cancel(String reason, Instant now) {
        active(); reason = clean(reason);
        if (reason == null || reason.length() > 500) throw invalid("Cancellation reason is required (maximum 500 characters)");
        return copy(details, invitationStatus, Status.cancelled, invitationRevision, declineReason, reason, result, resultNote, now);
    }
    public Interview recordResult(Result value, String note, Instant now) {
        if (status == Status.cancelled || invitationStatus != InvitationStatus.accepted)
            throw conflict("INVALID_INTERVIEW_STATE", "Only an accepted, non-cancelled interview can have a result");
        if (now.isBefore(details.endTime())) throw conflict("INTERVIEW_NOT_FINISHED", "Record results after the scheduled end");
        if (value == null) throw invalid("Result is required");
        note = clean(note);
        if (note != null && note.length() > 2000) throw invalid("Result note must not exceed 2000 characters");
        return copy(details, invitationStatus, Status.completed, invitationRevision, declineReason, cancelReason, value, note, now);
    }
    private void active() {
        if (status != Status.scheduled) throw conflict("INVALID_INTERVIEW_STATE", "Interview is cancelled or completed");
    }
    private static void future(Details details, Instant now) {
        if (!details.startTime().isAfter(now)) throw invalid("Interview must start in the future");
    }
    private Interview copy(Details d, InvitationStatus invitation, Status s, long revision, String decline, String cancel,
            Result r, String note, Instant now) {
        return new Interview(id, applicationId, jobId, companyId, applicantId, recruiterId, applicantEmail, jobTitle, companyName,
                candidateName, d, invitation, s, revision, decline, cancel, r, note, createdAt, now, version + 1);
    }
    private static String text(Map<String, Object> source, String key) { return source == null || source.get(key) == null ? null : source.get(key).toString(); }
    private static String clean(String value) { return value == null || value.isBlank() ? null : value.strip(); }
    public static ApplicationException invalid(String message) { return new ApplicationException(INVALID_INPUT, "VALIDATION_FAILED", message); }
    public static ApplicationException conflict(String code, String message) { return new ApplicationException(CONFLICT, code, message); }
    public static ApplicationException notFound() { return new ApplicationException(NOT_FOUND, "INTERVIEW_NOT_FOUND", "Interview not found"); }
}
