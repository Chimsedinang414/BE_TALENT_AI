package com.searchjob.application.usecase.model;

import com.searchjob.application.domain.Interview;
import java.time.*;
import java.util.*;

public final class InterviewModels {
    private InterviewModels() {}
    public record Caller(UUID userId, UUID companyId) { public boolean recruiter() { return companyId != null; } }
    public record Create(UUID applicationId, Interview.Details details, boolean sendInvitation) {}
    /** Null means unchanged. Switching mode clears the inapplicable address/URL in the domain. */
    public record Patch(String round, Instant startTime, Instant endTime, String timezone, Interview.Mode mode,
            String location, String meetingUrl, List<String> interviewers, String message) {
        public Interview.Details merge(Interview.Details d) {
            return new Interview.Details(round == null ? d.round() : round, startTime == null ? d.startTime() : startTime,
                    endTime == null ? d.endTime() : endTime, timezone == null ? d.timezone() : timezone,
                    mode == null ? d.mode() : mode, location == null ? d.location() : location,
                    meetingUrl == null ? d.meetingUrl() : meetingUrl, interviewers == null ? d.interviewers() : interviewers,
                    message == null ? d.message() : message);
        }
    }
    public record Filter(UUID applicationId, UUID jobId, Interview.Status status, Interview.InvitationStatus invitationStatus,
            Instant from, Instant to, int page, int pageSize) {}
    public record Page(List<Interview> items, long totalItems, int page, int pageSize) {}
    public record History(UUID id, UUID interviewId, UUID actorId, String action, Interview before, Interview after, Instant createdAt) {}
}
