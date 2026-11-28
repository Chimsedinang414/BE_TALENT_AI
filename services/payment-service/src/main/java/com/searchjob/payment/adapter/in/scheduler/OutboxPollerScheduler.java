package com.searchjob.payment.adapter.in.scheduler;

import com.searchjob.payment.application.port.in.ProcessOutboxUseCase;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Inbound scheduler adapter triggering outbox event relay periodically. */
@Component
@ConditionalOnProperty(name = "payment.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxPollerScheduler {

    private final ProcessOutboxUseCase processOutboxUseCase;

    public OutboxPollerScheduler(ProcessOutboxUseCase processOutboxUseCase) {
        this.processOutboxUseCase = processOutboxUseCase;
    }

    @Scheduled(fixedDelayString = "${payment.outbox.poll-interval-ms:1000}")
    public void pollOutbox() {
        processOutboxUseCase.processPendingOutboxEvents();
    }

    @Scheduled(fixedDelayString = "${payment.outbox.cleanup-interval-ms:86400000}")
    public void cleanupPublishedOutboxEvents() {
        processOutboxUseCase.cleanupPublishedOutboxEvents();
    }
}
