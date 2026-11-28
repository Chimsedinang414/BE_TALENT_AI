package com.searchjob.payment.application.service;

import com.searchjob.payment.application.port.in.PaymentWebhookUseCase;
import com.searchjob.payment.application.port.in.ReconcileExpiredOrdersUseCase;
import com.searchjob.payment.application.port.out.OrderPersistencePort;
import com.searchjob.payment.application.port.out.PaymentGatewayPort;
import com.searchjob.payment.application.port.out.PaymentGatewayResolverPort;
import com.searchjob.payment.application.port.out.TransactionPort;
import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import com.searchjob.payment.domain.model.PaymentLinkResult;
import com.searchjob.payment.domain.model.PaymentWebhookNotification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Pure application service reconciling expired pending orders against payment gateways. */
public class PendingOrderReconciliationService implements ReconcileExpiredOrdersUseCase {

    private static final Logger log = LoggerFactory.getLogger(PendingOrderReconciliationService.class);

    private final OrderPersistencePort orderRepository;
    private final PaymentGatewayResolverPort gatewayResolver;
    private final PaymentWebhookUseCase paymentWebhookUseCase;
    private final TransactionPort transactionPort;

    public PendingOrderReconciliationService(OrderPersistencePort orderRepository,
                                             PaymentGatewayResolverPort gatewayResolver,
                                             PaymentWebhookUseCase paymentWebhookUseCase,
                                             TransactionPort transactionPort) {
        this.orderRepository = orderRepository;
        this.gatewayResolver = gatewayResolver;
        this.paymentWebhookUseCase = paymentWebhookUseCase;
        this.transactionPort = transactionPort != null ? transactionPort : TransactionPort.direct();
    }

    @Override
    public void reconcileExpiredPendingOrders() {
        List<Order> expiredOrders = orderRepository.findExpiredOrders(OrderStatus.PENDING, Instant.now());
        if (expiredOrders.isEmpty()) {
            return;
        }

        log.info("Found {} expired pending orders to reconcile", expiredOrders.size());
        for (Order order : expiredOrders) {
            reconcileSingleOrder(order);
        }
    }

    private void reconcileSingleOrder(Order order) {
        try {
            PaymentGatewayPort gateway = gatewayResolver.get(order.getPaymentProvider());
            PaymentLinkResult info = gateway.getPaymentLinkInfo(order.getOrderCode(), order.getProviderOrderId());
            if ("PAID".equalsIgnoreCase(info.status())) {
                log.info("Order {} was paid according to gateway! Reconciling to PAID.", order.getOrderCode());
                String realTxnId = (info.providerTransactionId() != null && !info.providerTransactionId().isBlank())
                        ? info.providerTransactionId()
                        : "RECONCILE-" + order.getOrderCode();
                PaymentWebhookNotification notification = new PaymentWebhookNotification(
                        order.getOrderCode(),
                        info.paidAmount() != null ? info.paidAmount() : order.getAmount(),
                        realTxnId,
                        (info.paymentLinkId() != null && !info.paymentLinkId().isBlank())
                                ? info.paymentLinkId()
                                : order.getProviderOrderId(),
                        true
                );
                paymentWebhookUseCase.processTrustedNotification(
                        order.getPaymentProvider(), notification, "reconciled");
            } else {
                log.info("Order {} expired and was not paid. Marking as EXPIRED.", order.getOrderCode());
                markOrderExpired(order.getId());
            }
        } catch (Exception e) {
            log.error("Failed to sweep/reconcile expired order {}: {}", order.getOrderCode(), e.getMessage());
        }
    }

    private void markOrderExpired(UUID orderId) {
        transactionPort.inTransaction(() -> orderRepository.findByIdWithLock(orderId).ifPresent(order -> {
            if (order.getStatus() == OrderStatus.PENDING) {
                order.markExpired();
                orderRepository.saveOrder(order);
            }
        }));
    }
}
