package com.searchjob.payment.application.port.in;

/** Inbound port triggered by background schedulers to relay unpublished outbox events. */
public interface ProcessOutboxUseCase {
    void processPendingOutboxEvents();

    default void cleanupPublishedOutboxEvents() {
    }
}
