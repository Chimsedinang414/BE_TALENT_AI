package com.searchjob.jobpostingservice.infrastructure.messaging;

import com.searchjob.jobpostingservice.application.port.CompanyVisibilityPort;
import com.searchjob.jobpostingservice.application.port.UserVisibilityPort;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Consumes company suspension and user account events to update local visibility caches. */
@Component
public class CompanyAndUserEventsConsumer {

    private final ObjectMapper mapper;
    private final CompanyVisibilityPort companyVisibility;
    private final UserVisibilityPort userVisibility;
    private final Clock clock;

    public CompanyAndUserEventsConsumer(
            ObjectMapper mapper,
            CompanyVisibilityPort companyVisibility,
            UserVisibilityPort userVisibility,
            Clock clock) {
        this.mapper = mapper;
        this.companyVisibility = companyVisibility;
        this.userVisibility = userVisibility;
        this.clock = clock;
    }

    @KafkaListener(
            id = "jobsCompanyVisibility",
            topics = "${jobs.company-events-topic:searchjob.company.events}",
            groupId = "${jobs.company-visibility-consumer-group:job-posting-company-visibility}")
    @CacheEvict(cacheNames = "jobSearch", allEntries = true)
    public void consumeCompanyEvent(String message) {
        JsonNode event = mapper.readTree(message);
        String eventType = event.path("event_type").asText("");
        if (!"company.suspended".equals(eventType)
                && !"company.restored".equals(eventType)
                && !"company.verification_updated".equals(eventType)) {
            return;
        }
        String rawCompanyId = event.path("payload").path("company_id").asText(null);
        if (rawCompanyId == null || rawCompanyId.isBlank()) {
            return;
        }
        UUID companyId = UUID.fromString(rawCompanyId);
        Instant observedAt = parseTimestamp(event.path("timestamp").asText(null));
        JsonNode payload = event.path("payload");
        if ("company.verification_updated".equals(eventType)) {
            String verificationStatus = payload.path("verification_status").asText(null);
            if (verificationStatus != null && !verificationStatus.isBlank()) {
                companyVisibility.record(companyId, "VERIFIED".equals(verificationStatus), observedAt);
            }
            return;
        }
        String status = "company.suspended".equals(eventType) ? "SUSPENDED" : "ACTIVE";
        String verificationStatus = payload.path("verification_status").asText(null);
        if (verificationStatus != null && !verificationStatus.isBlank()) {
            companyVisibility.record(companyId, "VERIFIED".equals(verificationStatus), status, observedAt);
        } else {
            companyVisibility.recordStatus(companyId, status, observedAt);
        }
    }

    @KafkaListener(
            id = "jobsAuthVisibility",
            topics = "${jobs.auth-events-topic:auth-events}",
            groupId = "${jobs.auth-visibility-consumer-group:job-posting-auth-visibility}",
            autoStartup = "${jobs.auth-events-consumer-enabled:true}")
    @CacheEvict(cacheNames = "jobSearch", allEntries = true)
    public void consumeAuthEvent(String message) {
        JsonNode event = mapper.readTree(message);
        String eventType = event.path("event_type").asText("");
        if (!"UserLocked".equals(eventType)
                && !"UserUnlocked".equals(eventType)
                && !"UserDeleted".equals(eventType)) {
            return;
        }
        String rawUserId = event.path("payload").path("userId").asText(null);
        if (rawUserId == null || rawUserId.isBlank()) {
            return;
        }
        userVisibility.setLocked(
                UUID.fromString(rawUserId),
                !"UserUnlocked".equals(eventType));
    }

    private Instant parseTimestamp(String raw) {
        Instant now = clock.instant();
        if (raw == null || raw.isBlank()) {
            return now;
        }
        try {
            Instant parsed = Instant.parse(raw);
            // Clamp past event timestamps to now so outbox lag or minor clock skew cannot drop events.
            return parsed.isAfter(now) ? parsed : now;
        } catch (Exception ignored) {
            return now;
        }
    }
}
