package com.searchjob.subscription.adapter.in.messaging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.subscription.application.port.in.RecordFailedActivationCommand;
import com.searchjob.subscription.application.port.in.SubscriptionCompensationUseCase;
import com.searchjob.subscription.domain.exception.PlanNotFoundException;
import com.searchjob.subscription.dto.event.PaymentCompletedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Xử lý các message kích hoạt gói dịch vụ thất bại vĩnh viễn sau retry:
 * ghi nhận bảng failed_activations và đẩy sự kiện subscription.activation_failed
 * vào subscription.outbox để payment-service thực hiện Saga Compensation (hoàn tiền).
 */
@Service
public class SubscriptionCompensationAdapter {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionCompensationAdapter.class);
    private final SubscriptionCompensationUseCase compensationUseCase;
    private final ObjectMapper objectMapper;

    public SubscriptionCompensationAdapter(SubscriptionCompensationUseCase compensationUseCase,
                                           ObjectMapper objectMapper) {
        this.compensationUseCase = compensationUseCase;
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
        compensationUseCase.recordFailedActivation(new RecordFailedActivationCommand(
                ctx.orderId(), ctx.orderCode(), ctx.userId(), ctx.itemType(), ctx.itemId(), ctx.amount(),
                ctx.currency(), ctx.paymentProvider(), errorCode, errorMessage, rawPayload));
        if (ctx.orderId() == null) {
            log.warn("Cannot emit Saga compensation event because orderId is missing in payload");
        } else {
            log.warn("Recorded failed activation & queued Saga compensation event for orderId={} (reason={})",
                    ctx.orderId(), errorCode);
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
