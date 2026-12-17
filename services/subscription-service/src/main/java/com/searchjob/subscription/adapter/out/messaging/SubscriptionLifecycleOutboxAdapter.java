package com.searchjob.subscription.adapter.out.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.subscription.application.port.out.SubscriptionLifecycleOutboxPort;
import com.searchjob.subscription.domain.model.SubscriptionActivated;
import com.searchjob.subscription.domain.model.SubscriptionExpired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.HashMap;

public class SubscriptionLifecycleOutboxAdapter implements SubscriptionLifecycleOutboxPort {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final ApplicationEventPublisher eventPublisher;

    public SubscriptionLifecycleOutboxAdapter(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this(jdbcTemplate, objectMapper, null);
    }

    public SubscriptionLifecycleOutboxAdapter(
            JdbcTemplate jdbcTemplate,
            ObjectMapper objectMapper,
            ApplicationEventPublisher eventPublisher) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.eventPublisher = eventPublisher;
    }

    @Override
    public void enqueueActivated(SubscriptionActivated event) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("event_id", event.eventId());
            payload.put("event_type", "subscription.activated");
            payload.put("event_version", "1.0");
            payload.put("timestamp", event.timestamp());
            payload.put("source_service", "subscription-service");
            payload.put("correlation_id", event.eventId());
            Map<String, Object> eventPayload = new HashMap<>();
            eventPayload.put("subscription_id", event.subscriptionId());
            eventPayload.put("company_id",event.companyId());
            eventPayload.put("order_id", event.orderId());
            eventPayload.put("user_id", event.userId());
            eventPayload.put("user_email", event.userEmail());
            eventPayload.put("plan_code", event.planCode());
            eventPayload.put("plan_name", event.planName());
            eventPayload.put("amount", event.amount());
            eventPayload.put("currency", event.currency());
            eventPayload.put("valid_from", event.validFrom());
            eventPayload.put("valid_until", event.validUntil());
            payload.put("payload", eventPayload);
            String json = objectMapper.writeValueAsString(payload);
            jdbcTemplate.update(
                    "INSERT INTO subscription.outbox(aggregate_id, event_type, payload) VALUES (?, ?, CAST(? AS jsonb))",
                    event.subscriptionId().toString(), "subscription.activated", json);
            notifyOutboxEnqueued();
        } catch (Exception e) {
            throw new IllegalStateException("Could not save subscription.activated event to outbox", e);
        }
    }

    @Override
    public void enqueueExpired(SubscriptionExpired event) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("event_id", event.eventId());
            payload.put("event_type", "subscription.expired");
            payload.put("event_version", "1.0");
            payload.put("timestamp", event.timestamp());
            payload.put("source_service", "subscription-service");
            payload.put("correlation_id", event.eventId());
            Map<String, Object> eventPayload = new HashMap<>();
            eventPayload.put("subscription_id", event.subscriptionId());
            eventPayload.put("user_id", event.userId());
            eventPayload.put("plan_name", event.planName());
            eventPayload.put("expires_at", event.expiresAt());
            eventPayload.put("company_id",event.companyId());
            payload.put("payload", eventPayload);
            String json = objectMapper.writeValueAsString(payload);
            jdbcTemplate.update(
                    "INSERT INTO subscription.outbox(aggregate_id, event_type, payload) VALUES (?, ?, CAST(? AS jsonb))",
                    event.subscriptionId().toString(), "subscription.expired", json);
            notifyOutboxEnqueued();
        } catch (Exception e) {
            throw new IllegalStateException("Could not save subscription.expired event to outbox", e);
        }
    }

    private void notifyOutboxEnqueued() {
        if (eventPublisher != null) {
            eventPublisher.publishEvent(new SubscriptionOutboxPublisher.OutboxEnqueuedEvent());
        }
    }
}
