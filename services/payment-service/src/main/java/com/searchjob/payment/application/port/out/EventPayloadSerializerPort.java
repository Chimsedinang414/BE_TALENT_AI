package com.searchjob.payment.application.port.out;

import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.Refund;
import com.searchjob.payment.domain.model.Transaction;

import java.util.Optional;

/** Outbound port abstracting JSON serialization for outbox payloads and idempotency snapshots. */
public interface EventPayloadSerializerPort {

    String serializePaymentCompleted(Order order, Transaction transaction);

    String serializePaymentFailed(Order order, String errorCode, String errorMessage);

    String serializePaymentRefunded(Order order, Refund refund);

    String serializePaymentRefundRequested(Order order, Refund refund);

    String serializeOrderSnapshot(Order order);

    Optional<Order> deserializeOrderSnapshot(String rawJson);
}
