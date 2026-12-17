package com.searchjob.payment.adapter.in.scheduler;

import com.searchjob.payment.application.port.in.ProcessOutboxUseCase;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Inbound scheduler adapter triggering outbox event relay immediately after commit,
 * backed by a low-frequency fallback poll so serverless databases can auto-suspend when idle.
 */
@Component
@ConditionalOnProperty(name = "payment.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxPollerScheduler {

    public record OutboxEnqueuedEvent() {}

    private final ProcessOutboxUseCase processOutboxUseCase;
    private final Object publishMonitor = new Object();
    private final AtomicBoolean triggerQueued = new AtomicBoolean(false);
    private final ExecutorService relayExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "payment-outbox-relay");
        thread.setDaemon(true);
        return thread;
    });

    public OutboxPollerScheduler(ProcessOutboxUseCase processOutboxUseCase) {
        this.processOutboxUseCase = processOutboxUseCase;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onOutboxEnqueued(OutboxEnqueuedEvent ignored) {
        if (triggerQueued.compareAndSet(false, true)) {
            relayExecutor.execute(() -> {
                triggerQueued.set(false);
                pollOutbox();
            });
        }
    }

    @Scheduled(fixedDelayString = "${payment.outbox.poll-interval-ms:600000}")
    public void pollOutbox() {
        synchronized (publishMonitor) {
            processOutboxUseCase.processPendingOutboxEvents();
        }
    }

    @Scheduled(fixedDelayString = "${payment.outbox.cleanup-interval-ms:86400000}")
    public void cleanupPublishedOutboxEvents() {
        processOutboxUseCase.cleanupPublishedOutboxEvents();
    }

    @PreDestroy
    public void shutdownRelayExecutor() {
        relayExecutor.shutdownNow();
    }
}
