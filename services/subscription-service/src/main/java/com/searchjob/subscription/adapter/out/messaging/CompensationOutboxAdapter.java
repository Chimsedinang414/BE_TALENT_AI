package com.searchjob.subscription.adapter.out.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.subscription.application.port.out.CompensationOutboxPort;
import com.searchjob.subscription.domain.model.SubscriptionActivationFailed;
import com.searchjob.subscription.dto.event.SubscriptionActivationFailedEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;

public class CompensationOutboxAdapter implements CompensationOutboxPort {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final ApplicationEventPublisher eventPublisher;

    public CompensationOutboxAdapter(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this(jdbcTemplate, objectMapper, null);
    }

    public CompensationOutboxAdapter(
            JdbcTemplate jdbcTemplate,
            ObjectMapper objectMapper,
            ApplicationEventPublisher eventPublisher) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.eventPublisher = eventPublisher;
    }

    @Override
    public void enqueue(SubscriptionActivationFailed event) {
        try {
            SubscriptionActivationFailedEvent payload = new SubscriptionActivationFailedEvent(
                    event.eventId(), "subscription.activation_failed", event.timestamp(), "subscription-service",
                    event.orderId(), event.orderCode(), event.userId(), event.itemType(), event.itemId(),
                    event.amount(), event.currency(), event.paymentProvider(), event.errorCode(), event.errorMessage());
            String json = objectMapper.writeValueAsString(payload);
            jdbcTemplate.update(
                    "INSERT INTO subscription.outbox(aggregate_id, event_type, payload) VALUES (?, ?, CAST(? AS jsonb))",
                    event.orderId().toString(), "subscription.activation_failed", json);
            if (eventPublisher != null) {
                eventPublisher.publishEvent(new SubscriptionOutboxPublisher.OutboxEnqueuedEvent());
            }
        } catch (Exception e) {
            throw new IllegalStateException("Could not save subscription.activation_failed event to outbox", e);
        }
    }
}
