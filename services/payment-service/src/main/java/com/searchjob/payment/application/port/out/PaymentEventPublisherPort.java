package com.searchjob.payment.application.port.out;

import java.util.concurrent.CompletableFuture;

/** Outbound port for publishing serialized payment domain events to a message broker. */
public interface PaymentEventPublisherPort {
    CompletableFuture<Void> publish(String aggregateId, String payload);

    default CompletableFuture<Void> publishDlq(String aggregateId, String payload) {
        return publish(aggregateId, payload);
    }
}
