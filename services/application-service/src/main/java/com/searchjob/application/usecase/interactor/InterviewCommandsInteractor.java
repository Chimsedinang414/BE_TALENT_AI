package com.searchjob.application.usecase.interactor;

import com.searchjob.application.domain.*;
import com.searchjob.application.usecase.boundary.InterviewCommands;
import com.searchjob.application.usecase.gateway.*;
import com.searchjob.application.usecase.model.InterviewModels.*;
import java.time.Clock;
import java.util.*;
import java.util.function.*;

/** Explicit workflows share only transaction, authorization, audit and retry mechanics. */
public final class InterviewCommandsInteractor implements InterviewCommands {
    private final InterviewStore interviews;
    private final ApplicationCommandStore applications;
    private final ApplicationAuditGateway applicationAudit;
    private final UnitOfWork transactions;
    private final Clock clock;

    public InterviewCommandsInteractor(InterviewStore interviews, ApplicationCommandStore applications,
            ApplicationAuditGateway applicationAudit, UnitOfWork transactions, Clock clock) {
        this.interviews = interviews; this.applications = applications; this.applicationAudit = applicationAudit;
        this.transactions = transactions; this.clock = clock;
    }

    public Interview create(Context context, Create request) {
        requireRecruiter(context);
        return retryable(context, List.of("create", request), () -> {
            var app = application(request.applicationId(), context.caller());
            var interview = Interview.draft(app, context.caller().userId(), request.details(), clock.instant());
            if (request.sendInvitation()) {
                interview = interview.invite(clock.instant());
                reserve(interview);
                moveToInterview(app, context);
            }
            persist(null, interview, "created", request.sendInvitation() ? "interview.invited" : null, context);
            return interview;
        });
    }

    public Interview update(Context context, UUID id, long version, Patch patch) {
        requireRecruiter(context);
        return change(context, id, version, List.of("update", patch), (app, before) -> {
            Interview.requireEligible(app);
            var after = before.reschedule(patch.merge(before.details()), clock.instant());
            if (after == before) return before;
            reserve(after);
            boolean published = before.invitationStatus() != Interview.InvitationStatus.draft;
            persist(before, after, "updated", published ? "interview.rescheduled" : null, context);
            return after;
        });
    }

    public Interview send(Context context, UUID id, long version) {
        requireRecruiter(context);
        return change(context, id, version, "send", (app, before) -> {
            Interview.requireEligible(app);
            var after = before.invite(clock.instant());
            reserve(after);
            moveToInterview(app, context);
            persist(before, after, "invited", "interview.invited", context);
            return after;
        });
    }

    public Interview cancel(Context context, UUID id, long version, String reason) {
        requireRecruiter(context);
        return change(context, id, version, Arrays.asList("cancel", reason), (app, before) -> {
            var after = before.cancel(reason, clock.instant());
            persist(before, after, "cancelled", before.invitationStatus() == Interview.InvitationStatus.draft ? null : "interview.cancelled", context);
            return after;
        });
    }

    public Interview respond(Context context, UUID id, long version, long revision, Interview.InvitationStatus response, String reason) {
        if (context.caller().recruiter()) throw Interview.notFound();
        return change(context, id, version, Arrays.asList("respond", revision, response, reason), (app, before) -> {
            Interview.requireEligible(app);
            var after = before.respond(response, reason, revision, clock.instant());
            reserve(after);
            persist(before, after, "responded", "interview.responded", context);
            return after;
        });
    }

    public Interview result(Context context, UUID id, long version, Interview.Result result, String note) {
        requireRecruiter(context);
        return change(context, id, version, Arrays.asList("result", result, note), (app, before) -> {
            if (Set.of(ApplicationStatus.withdrawn, ApplicationStatus.rejected).contains(app.getStatus()))
                throw Interview.conflict("INVALID_APPLICATION_STATUS", "The application is no longer active");
            var after = before.recordResult(result, note, clock.instant());
            // Assessment remains internal; a hiring decision is a separate application command.
            persist(before, after, "result_recorded", null, context);
            return after;
        });
    }

    private Interview change(Context context, UUID id, long version, Object operation, BiFunction<JobApplication, Interview, Interview> action) {
        return retryable(context, List.of(operation, id, version), () -> {
            var reference = interviews.find(id).orElseThrow(Interview::notFound);
            var app = application(reference.applicationId(), context.caller());
            interviews.lockCandidate(app.getApplicantId());
            var before = interviews.find(id).orElseThrow(Interview::notFound);
            if (!context.caller().recruiter() && before.invitationStatus() == Interview.InvitationStatus.draft) throw Interview.notFound();
            before.requireVersion(version);
            return action.apply(app, before);
        });
    }

    private JobApplication application(UUID id, Caller caller) {
        return applications.findById(id).filter(app -> caller.recruiter()
                ? app.getCompanyId().equals(caller.companyId()) : app.getApplicantId().equals(caller.userId()))
                .orElseThrow(Interview::notFound);
    }
    private void reserve(Interview interview) {
        if (interview.invitationStatus() == Interview.InvitationStatus.draft || interview.invitationStatus() == Interview.InvitationStatus.declined) return;
        interviews.lockCandidate(interview.applicantId());
        if (interviews.overlaps(interview)) throw Interview.conflict("INTERVIEW_TIME_CONFLICT", "The candidate has an overlapping interview");
    }
    private void moveToInterview(JobApplication app, Context context) {
        if (app.getStatus() != ApplicationStatus.shortlisted) return;
        app.transitionTo(ApplicationStatus.interview_scheduled, app.getVersion(), clock.instant());
        applications.saveAndFlush(app);
        applicationAudit.record(app, "shortlisted", context.caller().userId(), "Interview invitation sent", context.correlationId(), "application.status_changed");
    }
    private void persist(Interview before, Interview after, String action, String event, Context context) {
        interviews.save(after);
        interviews.history(new History(UUID.randomUUID(), after.id(), context.caller().userId(), action, before, after, clock.instant()));
        if (event != null) interviews.event(after, before, event, context.caller().userId(), context.correlationId(), clock.instant());
    }
    private Interview retryable(Context context, Object input, Supplier<Interview> action) {
        String key = context.idempotencyKey();
        if (key != null && (key.isBlank() || key.length() > 200)) throw Interview.invalid("Invalid Idempotency-Key");
        String fingerprint = InterviewRequestFingerprint.of(input);
        return transactions.execute(() -> {
            if (key != null) {
                var replay = interviews.replay(context.caller().userId(), key, fingerprint);
                if (replay.isPresent()) {
                    application(replay.get().applicationId(), context.caller());
                    return replay.get();
                }
            }
            var result = action.get();
            if (key != null) interviews.remember(context.caller().userId(), key, fingerprint, result);
            return result;
        });
    }
    private static void requireRecruiter(Context context) { if (!context.caller().recruiter()) throw Interview.notFound(); }
}
