package com.searchjob.company.adapter.out.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.company.application.port.out.CompanyEvents;
import com.searchjob.company.domain.model.Company;
import jakarta.annotation.PostConstruct;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class CompanyEventOutbox implements CompanyEvents {
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final ApplicationEventPublisher eventPublisher;

    public CompanyEventOutbox(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this(jdbc, objectMapper, null);
    }

    @Autowired
    public CompanyEventOutbox(JdbcTemplate jdbc,
                              @Autowired(required = false) ObjectMapper objectMapper,
                              @Autowired(required = false) ApplicationEventPublisher eventPublisher) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper().findAndRegisterModules();
        this.eventPublisher = eventPublisher;
    }

    @PostConstruct
    public void initialize() {
        try {
            jdbc.execute("""
                    CREATE TABLE IF NOT EXISTS company.outbox (
                        id BIGSERIAL PRIMARY KEY,
                        aggregate_type VARCHAR(100) NOT NULL,
                        aggregate_id VARCHAR(100) NOT NULL,
                        event_type VARCHAR(100) NOT NULL,
                        payload JSONB NOT NULL,
                        created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
                        published_at TIMESTAMPTZ,
                        retry_count INTEGER NOT NULL DEFAULT 0
                    )
                    """);
            jdbc.execute("ALTER TABLE company.outbox ADD COLUMN IF NOT EXISTS aggregate_type VARCHAR(100) NOT NULL DEFAULT 'company'");
            jdbc.execute("CREATE INDEX IF NOT EXISTS idx_company_outbox_unpublished ON company.outbox(created_at) WHERE published_at IS NULL");
        } catch (Exception e) {
            // Ignored if H2 memory test db does not support raw PostgreSQL syntax
        }
    }

    public void recordVerification(Company company) {
        try {
            String event = objectMapper.writeValueAsString(Map.of(
                    "event_id", UUID.randomUUID().toString(),
                    "event_type", "company.verification_updated",
                    "event_version", "1.0",
                    "timestamp", Instant.now().toString(),
                    "source_service", "company-service",
                    "correlation_id", UUID.randomUUID().toString(),
                    "payload", Map.of(
                            "company_id", company.getId().toString(),
                            "user_id", company.getUserId().toString(),
                            "company_name", company.getName() == null ? "Doanh nghiệp" : company.getName(),
                            "contact_email", company.getContactEmail() == null ? "" : company.getContactEmail(),
                            "verification_status", company.getVerificationStatus().name())));
            jdbc.update("INSERT INTO company.outbox(aggregate_type, aggregate_id, event_type, payload) VALUES (?, ?, ?, CAST(? AS jsonb))",
                    "company", company.getId().toString(), "company.verification_updated", event);
            notifyOutboxEnqueued();
        } catch (Exception e) {
            throw new IllegalStateException("Could not save company verification event", e);
        }
    }

    public void recordIndustryDeleted(Long industryId) {
        try {
            String event = objectMapper.writeValueAsString(Map.of(
                    "event_id", UUID.randomUUID().toString(),
                    "event_type", "company.industry_deleted",
                    "event_version", "1.0",
                    "timestamp", Instant.now().toString(),
                    "source_service", "company-service",
                    "payload", Map.of("industry_id", industryId)));
            jdbc.update("INSERT INTO company.outbox(aggregate_type, aggregate_id, event_type, payload) VALUES (?, ?, ?, CAST(? AS jsonb))",
                    "industry", industryId.toString(), "company.industry_deleted", event);
            notifyOutboxEnqueued();
        } catch (Exception e) {
            throw new IllegalStateException("Could not save industry deletion event", e);
        }
    }

    @Override
    public void recordSuspension(Company company) {
        recordLifecycleEvent(company, "company.suspended", "CompanySuspended");
    }

    @Override
    public void recordRestoration(Company company) {
        recordLifecycleEvent(company, "company.restored", "CompanyRestored");
    }

    private void recordLifecycleEvent(Company company, String eventType, String label) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("company_id", company.getId().toString());
            if (company.getUserId() != null) {
                payload.put("user_id", company.getUserId().toString());
            }
            payload.put("status", company.getStatus() != null ? company.getStatus().name() : "ACTIVE");
            payload.put(
                    "verification_status",
                    company.getVerificationStatus() != null ? company.getVerificationStatus().name() : "PENDING");

            String event = objectMapper.writeValueAsString(Map.of(
                    "event_id", UUID.randomUUID().toString(),
                    "event_type", eventType,
                    "event_version", "1.0",
                    "timestamp", Instant.now().toString(),
                    "source_service", "company-service",
                    "correlation_id", UUID.randomUUID().toString(),
                    "payload", payload));
            jdbc.update("INSERT INTO company.outbox(aggregate_type, aggregate_id, event_type, payload) VALUES (?, ?, ?, CAST(? AS jsonb))",
                    "company", company.getId().toString(), eventType, event);
            notifyOutboxEnqueued();
        } catch (Exception e) {
            throw new IllegalStateException("Could not save " + label + " event", e);
        }
    }

    private void notifyOutboxEnqueued() {
        if (eventPublisher != null) {
            eventPublisher.publishEvent(new CompanyOutboxPublisher.OutboxEnqueuedEvent());
        }
    }
}
