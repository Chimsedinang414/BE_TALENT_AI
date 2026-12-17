package com.searchjob.application.infrastructure.persistence;

import com.searchjob.application.domain.JobApplication;
import com.searchjob.application.infrastructure.messaging.ApplicationOutboxPublisher;
import com.searchjob.application.usecase.gateway.ApplicationAuditGateway;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.util.*;

@Component
public class ApplicationAudit implements ApplicationAuditGateway {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final ApplicationEventPublisher eventPublisher;

    public ApplicationAudit(JdbcTemplate jdbc, ObjectMapper mapper) {
        this(jdbc, mapper, null);
    }

    @Autowired
    public ApplicationAudit(JdbcTemplate jdbc, ObjectMapper mapper,
            @Autowired(required = false) ApplicationEventPublisher eventPublisher) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.eventPublisher = eventPublisher;
    }
    public void record(JobApplication app, String previous, UUID actor, String note, UUID correlation, String eventType) {
        jdbc.update("""
            INSERT INTO application.status_history(id,application_id,previous_status,new_status,changed_by,note,created_at,application_version)
            VALUES (?,?,?,?,?,?,?,?)
            """, UUID.randomUUID(), app.getId(), previous, app.getStatus().name(), actor, note, Timestamp.from(app.getUpdatedAt()), app.getVersion());
        Map<String,Object> payload = new LinkedHashMap<>();
        payload.put("application_id", app.getId().toString()); payload.put("job_id", app.getJobId().toString());
        payload.put("applicant_id", app.getApplicantId().toString()); payload.put("company_id", app.getCompanyId().toString());
        payload.put("application_version", app.getVersion());
        Map<String, Object> applicant = app.getApplicantSnapshot();
        Map<String, Object> job = app.getJobSnapshot();
        if (applicant != null) payload.put("applicant_email", applicant.get("email"));
        if (job != null) payload.put("job_title", job.get("title"));
        if (eventType.equals("application.created")) {
            payload.put("status", "submitted");
            String recruiter = app.getNotificationRecruiterId();
            if (recruiter != null && !recruiter.isBlank()) payload.put("recruiter_id", recruiter);
            if (applicant != null && applicant.get("fullName") instanceof String name && !name.isBlank()) {
                payload.put("applicant_name", name.strip());
            }
        }
        else if (eventType.equals("application.withdrawn")) { if (note != null) payload.put("reason", note); }
        else {
            payload.put("previous_status", previous); payload.put("new_status", app.getStatus().name());
            payload.put("changed_by", actor.toString()); if (note != null) payload.put("note", note);
        }
        Map<String,Object> event = Map.of("event_id", UUID.randomUUID().toString(), "event_type", eventType,
                "event_version", "1.0", "timestamp", app.getUpdatedAt().toString(), "source_service", "application-service",
                "correlation_id", correlation.toString(), "payload", payload);
        jdbc.update("INSERT INTO application.outbox(aggregate_type,aggregate_id,event_type,payload) VALUES ('application',?,?,CAST(? AS jsonb))",
                app.getId().toString(), eventType, mapper.writeValueAsString(event));
        if (eventPublisher != null) {
            eventPublisher.publishEvent(new ApplicationOutboxPublisher.OutboxEnqueuedEvent());
        }
    }
}
