package com.searchjob.application.infrastructure.persistence;

import com.searchjob.application.domain.Interview;
import com.searchjob.application.infrastructure.messaging.ApplicationOutboxPublisher;
import com.searchjob.application.usecase.gateway.InterviewStore;
import com.searchjob.application.usecase.model.InterviewModels.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

@Component
public final class JdbcInterviewStore implements InterviewStore {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final ApplicationEventPublisher eventPublisher;

    public JdbcInterviewStore(JdbcTemplate jdbc, ObjectMapper mapper) {
        this(jdbc, mapper, null);
    }

    @Autowired
    public JdbcInterviewStore(JdbcTemplate jdbc, ObjectMapper mapper,
            @Autowired(required = false) ApplicationEventPublisher eventPublisher) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.eventPublisher = eventPublisher;
    }
    public Optional<Interview> find(UUID id) {
        return jdbc.query("SELECT document::text FROM application.interviews WHERE id = ?",
                (rs, n) -> mapper.readValue(rs.getString(1), Interview.class), id).stream().findFirst();
    }
    public void lockCandidate(UUID id) { lock("interview:candidate:" + id); }
    private void lock(String key) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> {}, key);
    }
    public boolean overlaps(Interview i) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT EXISTS (SELECT 1 FROM application.interviews
            WHERE applicant_id = ? AND id <> ? AND status = 'scheduled'
              AND invitation_status IN ('pending','accepted') AND start_time < ? AND end_time > ?)
            """, Boolean.class, i.applicantId(), i.id(), Timestamp.from(i.details().endTime()), Timestamp.from(i.details().startTime())));
    }
    public void save(Interview i) {
        int changed = jdbc.update("""
            INSERT INTO application.interviews(id,application_id,company_id,applicant_id,start_time,end_time,status,invitation_status,version,document)
            VALUES (?,?,?,?,?,?,?,?,?,CAST(? AS jsonb))
            ON CONFLICT(id) DO UPDATE SET start_time=excluded.start_time,end_time=excluded.end_time,status=excluded.status,
                invitation_status=excluded.invitation_status,version=excluded.version,document=excluded.document
            WHERE interviews.version = excluded.version - 1
            """, i.id(), i.applicationId(), i.companyId(), i.applicantId(), Timestamp.from(i.details().startTime()),
                Timestamp.from(i.details().endTime()), i.status().name(), i.invitationStatus().name(), i.version(), mapper.writeValueAsString(i));
        if (changed != 1) throw Interview.conflict("STALE_VERSION", "Interview changed; reload before retrying");
    }
    public void history(History h) {
        jdbc.update("INSERT INTO application.interview_history(id,interview_id,interview_version,document) VALUES (?,?,?,CAST(? AS jsonb))",
                h.id(), h.interviewId(), h.after().version(), mapper.writeValueAsString(h));
    }
    public boolean hasCompletedPassed(UUID applicationId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT EXISTS (SELECT 1 FROM application.interviews
                WHERE application_id = ? AND status = 'completed' AND document->>'result' = 'passed')
            """, Boolean.class, applicationId));
    }
    public List<Interview> scheduled(UUID applicationId) {
        return jdbc.query("SELECT document::text FROM application.interviews WHERE application_id=? AND status='scheduled' ORDER BY id",
                (rs, n) -> mapper.readValue(rs.getString(1), Interview.class), applicationId);
    }
    public void event(Interview i, Interview previous, String type, UUID actor, UUID correlation, Instant now) {
        var payload = new LinkedHashMap<String, Object>();
        payload.put("interview_id", i.id()); payload.put("application_id", i.applicationId());
        payload.put("job_id", i.jobId()); payload.put("company_id", i.companyId()); payload.put("applicant_id", i.applicantId());
        payload.put("applicant_email", i.applicantEmail()); payload.put("recruiter_id", i.recruiterId());
        payload.put("job_title", i.jobTitle()); payload.put("candidate_name", i.candidateName());
        payload.put("company_name", i.companyName());
        payload.put("start_time", i.details().startTime()); payload.put("end_time", i.details().endTime());
        payload.put("timezone", i.details().timezone()); payload.put("mode", i.details().mode());
        payload.put("meeting_url", i.details().meetingUrl()); payload.put("location", i.details().location());
        payload.put("round", i.details().round()); payload.put("message", i.details().message());
        payload.put("interviewers", i.details().interviewers()); payload.put("invitation_revision", i.invitationRevision());
        payload.put("interview_version", i.version()); payload.put("invitation_status", i.invitationStatus());
        payload.put("decline_reason", i.declineReason()); payload.put("cancel_reason", i.cancelReason()); payload.put("actor_id", actor);
        payload.put("previous_schedule", type.equals("interview.rescheduled") && previous != null ? previous.details() : null);
        var event = Map.of("event_id", UUID.randomUUID(), "event_type", type, "event_version", "1.0", "timestamp", now,
                "source_service", "application-service", "correlation_id", correlation, "payload", payload);
        // Key by application so status and interview events retain ordering in the existing topic.
        jdbc.update("INSERT INTO application.outbox(aggregate_type,aggregate_id,event_type,payload) VALUES ('interview',?,?,CAST(? AS jsonb))",
                i.applicationId().toString(), type, mapper.writeValueAsString(event));
        if (eventPublisher != null) {
            eventPublisher.publishEvent(new ApplicationOutboxPublisher.OutboxEnqueuedEvent());
        }
    }
    public Optional<Interview> replay(UUID actor, String key, String fingerprint) {
        lock("interview:request:" + actor + ":" + key);
        return jdbc.query("SELECT fingerprint,response::text FROM application.interview_requests WHERE actor_id=? AND request_key=?", (rs, n) -> {
            if (!fingerprint.equals(rs.getString(1))) throw Interview.conflict("IDEMPOTENCY_KEY_REUSED", "Idempotency-Key was used with a different request");
            return mapper.readValue(rs.getString(2), Interview.class);
        }, actor, key).stream().findFirst();
    }
    public void remember(UUID actor, String key, String fingerprint, Interview response) {
        jdbc.update("INSERT INTO application.interview_requests(actor_id,request_key,fingerprint,response) VALUES (?,?,?,CAST(? AS jsonb))",
                actor, key, fingerprint, mapper.writeValueAsString(response));
    }
}
