package com.searchjob.payment.adapter.in.scheduler;

import com.searchjob.payment.application.port.in.OrderUseCases;
import com.searchjob.payment.application.port.in.ReconcileExpiredOrdersUseCase;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Inbound scheduler adapter triggering periodic reconciliation of expired pending orders. */
@Component
@ConditionalOnProperty(name = "payment.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class PendingOrderSweeperScheduler {

    private final ReconcileExpiredOrdersUseCase reconcileExpiredOrdersUseCase;
    private final OrderUseCases orderUseCases;

    public PendingOrderSweeperScheduler(ReconcileExpiredOrdersUseCase reconcileExpiredOrdersUseCase) {
        this(reconcileExpiredOrdersUseCase, null);
    }

    @Autowired
    public PendingOrderSweeperScheduler(
            ReconcileExpiredOrdersUseCase reconcileExpiredOrdersUseCase,
            @Autowired(required = false) OrderUseCases orderUseCases) {
        this.reconcileExpiredOrdersUseCase = reconcileExpiredOrdersUseCase;
        this.orderUseCases = orderUseCases;
    }

    @Scheduled(
            fixedDelayString = "${payment.sweeper.interval-ms:900000}",
            initialDelayString = "${payment.sweeper.initial-delay-ms:900000}")
    public void sweepExpiredOrders() {
        reconcileExpiredOrdersUseCase.reconcileExpiredPendingOrders();
    }

    @Scheduled(fixedDelayString = "${payment.idempotency.cleanup-interval-ms:3600000}")
    public void cleanupExpiredIdempotencyKeys() {
        if (orderUseCases != null) {
            orderUseCases.purgeExpiredIdempotencyKeys();
        }
    }
}
