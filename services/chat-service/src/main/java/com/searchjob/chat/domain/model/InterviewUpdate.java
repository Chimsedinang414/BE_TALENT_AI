package com.searchjob.chat.domain.model;

import java.time.Instant;

/** Public snapshot at the time of the event, shared by history and live chat. */
public record InterviewUpdate(
        String interviewId, long version, long invitationRevision, String eventType,
        String status, Instant startTime, Instant endTime, String timezone,
        String mode, String location, String meetingUrl, String round) {
}
