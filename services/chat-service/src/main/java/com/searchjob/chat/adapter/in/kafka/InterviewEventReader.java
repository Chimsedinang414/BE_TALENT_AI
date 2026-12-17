package com.searchjob.chat.adapter.in.kafka;

import com.fasterxml.jackson.databind.JsonNode;
import com.searchjob.chat.domain.model.InterviewUpdate;
import com.searchjob.chat.domain.port.in.ConversationUseCase.InterviewEvent;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Read only public appointment fields from the application outbox. */
final class InterviewEventReader {
    private static final Set<String> TYPES = Set.of("interview.invited", "interview.rescheduled",
            "interview.responded", "interview.cancelled");

    private InterviewEventReader() {}

    static Optional<InterviewEvent> read(JsonNode root, String type, JsonNode p) {
        if (!TYPES.contains(type) || !"application-service".equals(root.path("source_service").asText())) {
            return Optional.empty();
        }
        try {
            String status = p.path("invitation_status").asText();
            if (!Set.of("accepted", "declined", "pending").contains(status)
                    || type.equals("interview.responded") && status.equals("pending")) {
                return Optional.empty();
            }
            if (type.equals("interview.cancelled")) status = "cancelled";
            Instant start = Instant.parse(p.path("start_time").asText());
            Instant end = Instant.parse(p.path("end_time").asText());
            String zone = ZoneId.of(p.path("timezone").asText()).getId();
            String mode = p.path("mode").asText();
            long version = p.path("interview_version").asLong(-1);
            long revision = p.path("invitation_revision").asLong(-1);
            if (!end.isAfter(start) || version < 1 || revision < 1 || !Set.of("online", "offline").contains(mode)) {
                return Optional.empty();
            }
            var update = new InterviewUpdate(UUID.fromString(p.path("interview_id").asText()).toString(),
                    version, revision, type, status, start, end, zone, mode,
                    p.path("location").asText(null), p.path("meeting_url").asText(null), p.path("round").asText(null));
            return Optional.of(new InterviewEvent(p.path("application_id").asText(), p.path("company_id").asText(),
                    p.path("job_id").asText(), p.path("recruiter_id").asText(), p.path("applicant_id").asText(),
                    p.path("job_title").asText(""), update));
        } catch (DateTimeException | IllegalArgumentException malformed) {
            return Optional.empty();
        }
    }
}
