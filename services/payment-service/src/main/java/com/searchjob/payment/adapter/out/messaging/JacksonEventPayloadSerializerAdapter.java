package com.searchjob.payment.adapter.out.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.adapter.out.messaging.dto.PaymentCompletedEvent;
import com.searchjob.payment.adapter.out.messaging.dto.PaymentFailedEvent;
import com.searchjob.payment.adapter.out.messaging.dto.PaymentRefundRequestedEvent;
import com.searchjob.payment.adapter.out.messaging.dto.PaymentRefundedEvent;
import com.searchjob.payment.application.port.out.EventPayloadSerializerPort;
import com.searchjob.payment.domain.model.ItemType;
import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import com.searchjob.payment.domain.model.Refund;
import com.searchjob.payment.domain.model.Transaction;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Jackson adapter implementing {@link EventPayloadSerializerPort} for outbox events and idempotency snapshots. */
@Component
public class JacksonEventPayloadSerializerAdapter implements EventPayloadSerializerPort {

    private final ObjectMapper objectMapper;

    public JacksonEventPayloadSerializerAdapter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper().findAndRegisterModules();
    }

    @Override
    public String serializePaymentCompleted(Order order, Transaction transaction) {
        PaymentCompletedEvent event = PaymentCompletedEvent.of(
                order.getId(),
                order.getOrderCode(),
                order.getUserId(),
                order.getUserEmail(),
                order.getItemType().name(),
                order.getItemId(),
                order.getAmount(),
                order.getCurrency(),
                transaction.getId(),
                transaction.getProvider(),
                transaction.getProviderTxnId(),
                Instant.now()
        );
        var payload = objectMapper.<com.fasterxml.jackson.databind.node.ObjectNode>valueToTree(event);
        payload.set("companyId", objectMapper.valueToTree(order.getCompanyId()));
        payload.set("planSnapshot", objectMapper.valueToTree(order.getPlanSnapshot()));
        return writeJson(payload, "payment.completed");
    }

    @Override
    public String serializePaymentFailed(Order order, String errorCode, String errorMessage) {
        PaymentFailedEvent event = PaymentFailedEvent.of(
                order.getId(),
                order.getOrderCode(),
                order.getUserId(),
                order.getUserEmail(),
                order.getAmount(),
                order.getCurrency(),
                order.getPaymentProvider(),
                errorCode,
                errorMessage
        );
        return writeJson(event, "payment.failed");
    }

    @Override
    public String serializePaymentRefunded(Order order, Refund refund) {
        PaymentRefundedEvent event = PaymentRefundedEvent.of(
                refund.getId(),
                order.getId(),
                order.getOrderCode(),
                order.getUserId(),
                order.getItemType().name(),
                order.getItemId(),
                refund.getAmount(),
                refund.getCurrency(),
                refund.getProvider(),
                refund.getProviderRefundId(),
                refund.getReason(),
                refund.getSource().name(),
                Instant.now()
        );
        var payload = objectMapper.<com.fasterxml.jackson.databind.node.ObjectNode>valueToTree(event);
        payload.set("companyId", objectMapper.valueToTree(order.getCompanyId()));
        return writeJson(payload, "payment.refunded");
    }

    @Override
    public String serializePaymentRefundRequested(Order order, Refund refund) {
        PaymentRefundRequestedEvent event = PaymentRefundRequestedEvent.of(
                refund.getId(),
                order.getId(),
                order.getOrderCode(),
                order.getUserId(),
                order.getItemType().name(),
                order.getItemId(),
                refund.getAmount(),
                refund.getCurrency(),
                refund.getProvider(),
                refund.getStatus().name(),
                refund.getReason(),
                refund.getSource().name()
        );
        return writeJson(event, "payment.refund_requested");
    }

    @Override
    public String serializeOrderSnapshot(Order order) {
        OrderSnapshotPayload payload = new OrderSnapshotPayload(
                order.getId(),
                order.getOrderCode(),
                order.getUserId(),
                order.getUserEmail(),
                order.getItemType(),
                order.getItemId(),
                order.getPaymentProvider(),
                order.getProviderOrderId(),
                order.getAmount(),
                order.getCurrency(),
                order.getDescription(),
                order.getStatus(),
                order.getPaymentUrl(),
                order.getQrCodeUrl(),
                order.getAppToAppToken(),
                order.getExpiresAt(),
                order.getCreatedAt(),
                order.getUpdatedAt(),
                order.getCompanyId(),
                order.getPlanSnapshot()
        );
        return writeJson(payload, "order.snapshot");
    }

    @Override
    public Optional<Order> deserializeOrderSnapshot(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return Optional.empty();
        }
        try {
            OrderSnapshotPayload payload = objectMapper.readValue(rawJson, OrderSnapshotPayload.class);
            Order order = new Order(
                    payload.orderId(),
                    payload.orderCode(),
                    payload.userId(),
                    payload.itemType(),
                    payload.itemId(),
                    payload.amount(),
                    payload.currency(),
                    payload.description(),
                    payload.status(),
                    payload.paymentUrl(),
                    payload.qrCodeUrl(),
                    payload.expiresAt()
            );
            order.setPaymentProvider(payload.paymentProvider());
            order.setProviderOrderId(payload.providerOrderId());
            order.setAppToAppToken(payload.appToAppToken());
            order.setUserEmail(payload.userEmail());
            order.setCompanyId(payload.companyId());
            order.setPlanSnapshot(payload.planSnapshot());
            order.setCreatedAt(payload.createdAt());
            order.setUpdatedAt(payload.updatedAt());
            return Optional.of(order);
        } catch (JsonProcessingException e) {
            return Optional.empty();
        }
    }

    private String writeJson(Object value, String label) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize payload for " + label, e);
        }
    }

    private record OrderSnapshotPayload(
            UUID orderId,
            Long orderCode,
            UUID userId,
            String userEmail,
            ItemType itemType,
            String itemId,
            String paymentProvider,
            String providerOrderId,
            BigDecimal amount,
            String currency,
            String description,
            OrderStatus status,
            String paymentUrl,
            String qrCodeUrl,
            String appToAppToken,
            Instant expiresAt,
            Instant createdAt,
            Instant updatedAt,
            UUID companyId,
            com.searchjob.payment.domain.model.PurchasedPlan planSnapshot
    ) {
    }
}
