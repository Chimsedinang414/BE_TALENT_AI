package com.searchjob.payment.application.port.in;

/** Inbound port triggered by background schedulers to reconcile expired pending orders. */
public interface ReconcileExpiredOrdersUseCase {
    void reconcileExpiredPendingOrders();
}
