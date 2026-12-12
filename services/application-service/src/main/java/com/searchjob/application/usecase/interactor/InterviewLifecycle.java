package com.searchjob.application.usecase.interactor;

import com.searchjob.application.domain.*;
import com.searchjob.application.usecase.gateway.InterviewStore;
import com.searchjob.application.usecase.model.InterviewModels.History;
import java.time.Clock;
import java.util.*;

/** Called in the existing application transaction, after its parent row is locked. */
public final class InterviewLifecycle {
    private final InterviewStore interviews;
    private final Clock clock;
    public InterviewLifecycle(InterviewStore interviews, Clock clock) { this.interviews = interviews; this.clock = clock; }
    public void applicationChanged(JobApplication application, UUID actor, UUID correlation) {
        if (!Set.of(ApplicationStatus.withdrawn, ApplicationStatus.rejected, ApplicationStatus.hired).contains(application.getStatus())) return;
        interviews.lockCandidate(application.getApplicantId());
        for (var before : interviews.scheduled(application.getId())) {
            // Past appointments may still need an assessment; only future/in-progress appointments are cancelled.
            if (!before.details().endTime().isAfter(clock.instant())) continue;
            var after = before.cancel("Application " + application.getStatus().name(), clock.instant());
            interviews.save(after);
            interviews.history(new History(UUID.randomUUID(), after.id(), actor, "application_closed", before, after, clock.instant()));
            if (before.invitationStatus() != Interview.InvitationStatus.draft)
                interviews.event(after, before, "interview.cancelled", actor, correlation, clock.instant());
        }
    }
}
