package com.searchjob.subscription.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.subscription.dto.event.PaymentCompletedEvent;
import com.searchjob.subscription.dto.event.SubscriptionActivationFailedEvent;
import com.searchjob.subscription.entity.FailedActivation;
import com.searchjob.subscription.exception.PlanNotFoundException;
import com.searchjob.subscription.repository.FailedActivationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * Xử lý các message kích hoạt gói dịch vụ thất bại vĩnh viễn sau retry:
 * ghi nhận bảng failed_activations và đẩy sự kiện subscription.activation_failed
 * vào subscription.outbox để payment-service thực hiện Saga Compensation (hoàn tiền).
 */
@Service
public class SubscriptionCompensationService {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionCompensationService.class);
    private static final String SUBSCRIPTION_ITEM_TYPE = "SUBSCRIPTION";

    private final FailedActivationRepository failedActivationRepository;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    @Autowired
    public SubscriptionCompensationService(FailedActivationRepository failedActivationRepository,
                                           @Autowired(required = false) JdbcTemplate jdbcTemplate,
                                           ObjectMapper objectMapper) {
        this.failedActivationRepository = failedActivationRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void handlePermanentFailure(String rawPayload, Throwable cause) {
        Throwable root = unwrapCause(cause);
        String errorCode = resolveErrorCode(root);
        String errorMessage = root != null && root.getMessage() != null
                ? root.getMessage()
                : "Subscription activation failed permanently";

        ParsedOrderContext ctx = parseOrderContext(rawPayload);
        if (ctx.itemType() != null && !SUBSCRIPTION_ITEM_TYPE.equalsIgnoreCase(ctx.itemType())) {
            log.debug("Skipping compensation for non-subscription itemType {}", ctx.itemType());
            return;
        }

        if (ctx.orderId() != null) {
            Optional<FailedActivation> existing = failedActivationRepository.findByOrderId(ctx.orderId());
            if (existing.isPresent()) {
                log.info("Compensation already recorded for orderId {}. Skipping duplicate.", ctx.orderId());
                return;
            }
        }

        FailedActivation failed = new FailedActivation();
        failed.setId(UUID.randomUUID());
        failed.setOrderId(ctx.orderId());
        failed.setOrderCode(ctx.orderCode());
        failed.setUserId(ctx.userId());
        failed.setItemId(ctx.itemId());
        failed.setAmount(ctx.amount());
        failed.setCurrency(ctx.currency());
        failed.setPaymentProvider(ctx.paymentProvider());
        failed.setErrorCode(errorCode);
        failed.setErrorMessage(errorMessage);
        failed.setRawPayload(rawPayload != null ? rawPayload : "");
        failed.setStatus(ctx.orderId() != null ? "COMPENSATION_REQUESTED" : "DLQ_UNPARSEABLE");
        failedActivationRepository.save(failed);

        if (ctx.orderId() == null) {
            log.warn("Cannot emit Saga compensation event because orderId is missing in payload");
            return;
        }

        SubscriptionActivationFailedEvent event = SubscriptionActivationFailedEvent.of(
                ctx.orderId(),
                ctx.orderCode(),
                ctx.userId(),
                ctx.itemType() != null ? ctx.itemType() : SUBSCRIPTION_ITEM_TYPE,
                ctx.itemId(),
                ctx.amount(),
                ctx.currency(),
                ctx.paymentProvider(),
                errorCode,
                errorMessage
        );

        saveOutboxEvent(ctx.orderId().toString(), "subscription.activation_failed", event);
        log.warn("Recorded failed activation & queued Saga compensation event for orderId={} (reason={})",
                ctx.orderId(), errorCode);
    }

    protected void saveOutboxEvent(String aggregateId, String eventType, Object eventPayload) {
        if (jdbcTemplate == null) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(eventPayload);
            jdbcTemplate.update(
                    "INSERT INTO subscription.outbox(aggregate_id, event_type, payload) VALUES (?, ?, CAST(? AS jsonb))",
                    aggregateId, eventType, json
            );
        } catch (Exception e) {
            throw new IllegalStateException("Could not save " + eventType + " event to outbox", e);
        }
    }

    private ParsedOrderContext parseOrderContext(String rawPayload) {
        if (rawPayload == null || rawPayload.isBlank()) {
            return ParsedOrderContext.empty();
        }
        try {
            PaymentCompletedEvent event = objectMapper.readValue(rawPayload, PaymentCompletedEvent.class);
            if (event.orderId() != null) {
                return new ParsedOrderContext(
                        event.orderId(),
                        event.orderCode(),
                        event.userId(),
                        event.itemType(),
                        event.itemId(),
                        event.amount(),
                        event.currency(),
                        event.paymentProvider()
                );
            }
        } catch (Exception ignored) {
            // Fallback to tolerant tree parsing below
        }

        try {
            JsonNode root = objectMapper.readTree(rawPayload);
            JsonNode node = root.has("payload") && root.get("payload").isObject() ? root.get("payload") : root;
            UUID orderId = parseUuid(text(node, "orderId", "order_id"));
            Long orderCode = node.hasNonNull("orderCode") ? node.get("orderCode").asLong()
                    : (node.hasNonNull("order_code") ? node.get("order_code").asLong() : null);
            UUID userId = parseUuid(text(node, "userId", "user_id"));
            String itemType = text(node, "itemType", "item_type");
            String itemId = text(node, "itemId", "item_id");
            BigDecimal amount = node.hasNonNull("amount") ? new BigDecimal(node.get("amount").asText()) : null;
            String currency = text(node, "currency", "currency");
            String provider = text(node, "provider", "paymentProvider");
            return new ParsedOrderContext(orderId, orderCode, userId, itemType, itemId, amount, currency, provider);
        } catch (Exception e) {
            return ParsedOrderContext.empty();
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

    private static Throwable unwrapCause(Throwable throwable) {
        Throwable current = throwable;
        while (current != null && current.getCause() != null && current.getCause() != current) {
            if (current instanceof PlanNotFoundException) {
                return current;
            }
            current = current.getCause();
        }
        return current;
    }

    private static String resolveErrorCode(Throwable root) {
        if (root instanceof PlanNotFoundException) {
            return "PLAN_NOT_FOUND";
        }
        if (root instanceof IllegalArgumentException) {
            return "INVALID_PAYMENT_EVENT";
        }
        return "SUBSCRIPTION_ACTIVATION_FAILED";
    }

    private record ParsedOrderContext(
            UUID orderId,
            Long orderCode,
            UUID userId,
            String itemType,
            String itemId,
            BigDecimal amount,
            String currency,
            String paymentProvider
    ) {
        static ParsedOrderContext empty() {
            return new ParsedOrderContext(null, null, null, null, null, null, null, null);
        }
    }
}
