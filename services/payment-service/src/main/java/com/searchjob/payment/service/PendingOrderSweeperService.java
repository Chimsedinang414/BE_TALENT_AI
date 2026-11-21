package com.searchjob.payment.service;

import com.searchjob.payment.entity.Order;
import com.searchjob.payment.entity.OrderStatus;
import com.searchjob.payment.gateway.PaymentGatewayPort;
import com.searchjob.payment.gateway.PaymentGatewayRegistry;
import com.searchjob.payment.gateway.PaymentLinkResult;
import com.searchjob.payment.gateway.PaymentWebhookNotification;
import com.searchjob.payment.application.port.out.OrderPersistencePort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
@ConditionalOnProperty(name = "payment.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class PendingOrderSweeperService {

    private static final Logger log = LoggerFactory.getLogger(PendingOrderSweeperService.class);

    private final OrderPersistencePort orderRepository;
    private final PaymentGatewayRegistry gatewayRegistry;
    private final PaymentWebhookService paymentWebhookService;

    public PendingOrderSweeperService(OrderPersistencePort orderRepository,
                                      PaymentGatewayRegistry gatewayRegistry,
                                      PaymentWebhookService paymentWebhookService) {
        this.orderRepository = orderRepository;
        this.gatewayRegistry = gatewayRegistry;
        this.paymentWebhookService = paymentWebhookService;
    }

    @Scheduled(fixedDelayString = "${payment.sweeper.interval-ms:300000}")
    public void sweepExpiredPendingOrders() {
        List<Order> expiredOrders = orderRepository.findExpiredOrders(OrderStatus.PENDING, Instant.now());
        if (expiredOrders.isEmpty()) {
            return;
        }

        log.info("Found {} expired pending orders to reconcile", expiredOrders.size());

        for (Order order : expiredOrders) {
            try {
                PaymentGatewayPort paymentGatewayPort = gatewayRegistry.get(order.getPaymentProvider());
                PaymentLinkResult info = paymentGatewayPort.getPaymentLinkInfo(
                        order.getOrderCode(), order.getProviderOrderId());
                if ("PAID".equalsIgnoreCase(info.status())) {
                    log.info("Order {} was paid according to gateway! Reconciling to PAID.", order.getOrderCode());
                    PaymentWebhookNotification notification = new PaymentWebhookNotification(
                            order.getOrderCode(),
                            order.getAmount(),
                            "RECONCILE-" + order.getOrderCode(),
                            info.paymentLinkId(),
                            true
                    );
                    paymentWebhookService.processTrustedNotification(
                            order.getPaymentProvider(), notification, "reconciled");
                } else {
                    log.info("Order {} expired and was not paid. Marking as EXPIRED.", order.getOrderCode());
                    markOrderExpired(order.getId());
                }
            } catch (Exception e) {
                log.error("Failed to sweep/reconcile expired order {}: {}", order.getOrderCode(), e.getMessage());
            }
        }
    }

    @Transactional
    public void markOrderExpired(java.util.UUID orderId) {
        orderRepository.findOrderById(orderId).ifPresent(order -> {
            order.setStatus(OrderStatus.EXPIRED);
            orderRepository.saveOrder(order);
        });
    }
}
