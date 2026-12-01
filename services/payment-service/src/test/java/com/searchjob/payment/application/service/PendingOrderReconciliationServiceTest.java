package com.searchjob.payment.application.service;

import com.searchjob.payment.adapter.out.gateway.PaymentGatewayRegistry;
import com.searchjob.payment.application.port.in.PaymentWebhookUseCase;
import com.searchjob.payment.application.port.out.OrderPersistencePort;
import com.searchjob.payment.application.port.out.PaymentGatewayPort;
import com.searchjob.payment.application.port.out.TransactionPort;
import com.searchjob.payment.domain.model.ItemType;
import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import com.searchjob.payment.domain.model.PageQuery;
import com.searchjob.payment.domain.model.PagedResult;
import com.searchjob.payment.domain.model.PaymentLinkCommand;
import com.searchjob.payment.domain.model.PaymentLinkResult;
import com.searchjob.payment.domain.model.PaymentWebhookNotification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PendingOrderReconciliationServiceTest {

    private InMemoryOrderPort orderRepository;
    private StubGateway momoGateway;
    private RecordingWebhookUseCase webhookUseCase;
    private PendingOrderReconciliationService reconciliationService;

    @BeforeEach
    void setUp() {
        orderRepository = new InMemoryOrderPort();
        momoGateway = new StubGateway();
        webhookUseCase = new RecordingWebhookUseCase();
        reconciliationService = new PendingOrderReconciliationService(
                orderRepository,
                new PaymentGatewayRegistry(List.of(momoGateway)),
                webhookUseCase,
                TransactionPort.direct()
        );
    }

    @Test
    @DisplayName("should pass real providerTransactionId from gateway query when reconciling PAID order")
    void should_reconcile_paid_expired_order_with_real_provider_txn_id() {
        Order expiredPending = new Order(
                UUID.randomUUID(), 202601L, UUID.randomUUID(), ItemType.SUBSCRIPTION, "PRO",
                BigDecimal.valueOf(1499000), "VND", "Pro plan", OrderStatus.PENDING,
                "https://momo.vn/pay", "qr", Instant.now().minusSeconds(120));
        expiredPending.setPaymentProvider("MOMO");
        expiredPending.setProviderOrderId("202601");
        orderRepository.saveOrder(expiredPending);

        momoGateway.nextInfo = new PaymentLinkResult(
                202601L, "", "", "202601", "PAID", "4099887766", BigDecimal.valueOf(1499000));

        reconciliationService.reconcileExpiredPendingOrders();

        assertThat(webhookUseCase.lastNotification).isNotNull();
        assertThat(webhookUseCase.lastNotification.providerTransactionId()).isEqualTo("4099887766");
        assertThat(webhookUseCase.lastNotification.amount()).isEqualByComparingTo(BigDecimal.valueOf(1499000));
        assertThat(expiredPending.getStatus()).isEqualTo(OrderStatus.PENDING);
    }

    @Test
    @DisplayName("should not overwrite order to EXPIRED if locked order became PAID concurrently")
    void should_not_overwrite_paid_order_when_marking_expired() {
        Order order = new Order(
                UUID.randomUUID(), 202602L, UUID.randomUUID(), ItemType.SUBSCRIPTION, "BASIC",
                BigDecimal.valueOf(499000), "VND", "Basic", OrderStatus.PENDING,
                "https://momo.vn/pay", "qr", Instant.now().minusSeconds(120));
        order.setPaymentProvider("MOMO");
        orderRepository.saveOrder(order);

        momoGateway.nextInfo = new PaymentLinkResult(202602L, "", "", "202602", "PENDING", null, null);
        // Simulate concurrent webhook marking the order PAID right before lock acquisition in markOrderExpired
        orderRepository.flipPaidOnLock = true;

        reconciliationService.reconcileExpiredPendingOrders();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
    }

    private static class RecordingWebhookUseCase implements PaymentWebhookUseCase {
        PaymentWebhookNotification lastNotification;

        @Override public void processVietQrWebhook(String rawPayload, String headersJson, String ipAddress) {}
        @Override public void processWebhook(String provider, String rawPayload, String headersJson, String ipAddress) {}
        @Override public void processTrustedNotification(String provider, PaymentWebhookNotification notification, String rawPayload) {
            this.lastNotification = notification;
        }
    }

    private static class StubGateway implements PaymentGatewayPort {
        PaymentLinkResult nextInfo = new PaymentLinkResult(0L, "", "", "", "PENDING");

        @Override public PaymentLinkResult createPaymentLink(PaymentLinkCommand command) {
            throw new UnsupportedOperationException();
        }
        @Override public PaymentWebhookNotification parseAndVerifyWebhook(String rawPayload) {
            throw new UnsupportedOperationException();
        }
        @Override public PaymentLinkResult getPaymentLinkInfo(Long orderCode) {
            return nextInfo;
        }
        @Override public boolean cancelPaymentLink(Long orderCode, String cancellationReason) {
            return false;
        }
        @Override public String getProviderName() {
            return "MOMO";
        }
    }

    private static class InMemoryOrderPort implements OrderPersistencePort {
        final Map<UUID, Order> orders = new HashMap<>();
        boolean flipPaidOnLock = false;

        @Override public Optional<Order> findByOrderCode(Long orderCode) { return Optional.empty(); }
        @Override public Optional<Order> findByOrderCodeWithLock(Long orderCode) { return Optional.empty(); }
        @Override public Optional<Order> findByIdWithLock(UUID id) {
            Order order = orders.get(id);
            if (order != null && flipPaidOnLock) {
                order.markPaid();
            }
            return Optional.ofNullable(order);
        }
        @Override public Optional<Order> findOrderById(UUID id) { return Optional.ofNullable(orders.get(id)); }
        @Override public Order saveOrder(Order order) { orders.put(order.getId(), order); return order; }
        @Override public List<Order> findByUserIdOrderByCreatedAtDesc(UUID userId) { return List.of(); }
        @Override public PagedResult<Order> findByUserIdOrderByCreatedAtDesc(UUID userId, PageQuery pageQuery) { return PagedResult.empty(pageQuery); }
        @Override public PagedResult<Order> findByUserIdAndStatusOrderByCreatedAtDesc(UUID userId, OrderStatus status, PageQuery pageQuery) { return PagedResult.empty(pageQuery); }
        @Override public List<Order> findExpiredOrders(OrderStatus status, Instant now) {
            return orders.values().stream()
                    .filter(o -> o.getStatus() == status && o.getExpiresAt().isBefore(now))
                    .toList();
        }
        @Override public PagedResult<Order> findAllOrders(OrderStatus status, UUID userId, String paymentProvider, PageQuery pageQuery) { return PagedResult.empty(pageQuery); }
        @Override public long countOrders() { return orders.size(); }
        @Override public long countOrdersByStatus(OrderStatus status) { return 0; }
        @Override public BigDecimal sumAmountByStatus(OrderStatus status) { return BigDecimal.ZERO; }
        @Override public Map<String, BigDecimal> sumRevenueByProvider() { return Map.of(); }
    }
}
