package com.searchjob.payment.adapter.in.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.application.port.in.RefundUseCases;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Inbound Kafka consumer adapter listening to subscription Saga failure events
 * and delegating compensation refunds to {@link RefundUseCases}.
 */
@Component
@ConditionalOnProperty(name = "spring.kafka.enabled", havingValue = "true", matchIfMissing = true)
public class SubscriptionCompensationConsumer {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionCompensationConsumer.class);
    private static final String ACTIVATION_FAILED_EVENT = "subscription.activation_failed";

    private final RefundUseCases refundService;
    private final ObjectMapper objectMapper;

    public SubscriptionCompensationConsumer(RefundUseCases refundService, ObjectMapper objectMapper) {
        this.refundService = refundService;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "${payment.kafka.subscription-topic:searchjob.subscription.events}",
                   groupId = "${spring.kafka.consumer.group-id:payment-service-group}")
    public void onSubscriptionEvent(String messagePayload) {
        try {
            JsonNode root = objectMapper.readTree(messagePayload);
            String eventType = text(root, "eventType", "event_type");
            if (!ACTIVATION_FAILED_EVENT.equalsIgnoreCase(eventType)) {
                return;
            }

            JsonNode payload = root.has("payload") && root.get("payload").isObject() ? root.get("payload") : root;
            UUID orderId = parseUuid(text(payload, "orderId", "order_id"));
            Long orderCode = payload.hasNonNull("orderCode") ? payload.get("orderCode").asLong()
                    : (payload.hasNonNull("order_code") ? payload.get("order_code").asLong() : null);

            if (orderId == null && orderCode == null) {
                throw new IllegalArgumentException("subscription.activation_failed missing both orderId and orderCode");
            }

            String errorCode = text(payload, "errorCode", "error_code");
            String errorMessage = text(payload, "errorMessage", "error_message");
            String reason = "Hoàn tiền bù trừ do lỗi đăng ký gói ("
                    + (errorCode != null ? errorCode : "SUBSCRIPTION_FAILED")
                    + (errorMessage != null ? ": " + errorMessage : "") + ")";

            log.warn("Received Saga compensation event {} for orderId={}, orderCode={}",
                    ACTIVATION_FAILED_EVENT, orderId, orderCode);
            refundService.compensateFailedSubscription(orderId, orderCode, reason);
        } catch (JsonProcessingException e) {
            log.error("Malformed subscription event JSON (payloadLength={})",
                    messagePayload != null ? messagePayload.length() : 0, e);
            throw new IllegalArgumentException("Malformed subscription event payload", e);
        } catch (RuntimeException e) {
            log.error("Failed to process subscription event (payloadLength={})",
                    messagePayload != null ? messagePayload.length() : 0, e);
            throw e;
        }
    }

    private static String text(JsonNode node, String primary, String fallback) {
        if (node.hasNonNull(primary)) {
            return node.get(primary).asText();
        }
        if (node.hasNonNull(fallback)) {
            return node.get(fallback).asText();
        }
        return null;
    }

    private static UUID parseUuid(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
