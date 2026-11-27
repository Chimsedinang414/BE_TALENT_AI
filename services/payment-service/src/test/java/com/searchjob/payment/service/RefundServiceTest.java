package com.searchjob.payment.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.application.port.out.OrderPersistencePort;
import com.searchjob.payment.application.port.out.OutboxPersistencePort;
import com.searchjob.payment.application.port.out.RefundPersistencePort;
import com.searchjob.payment.application.port.out.TransactionPersistencePort;
import com.searchjob.payment.dto.request.CompleteManualRefundRequest;
import com.searchjob.payment.dto.request.RefundRequest;
import com.searchjob.payment.dto.response.RefundResponse;
import com.searchjob.payment.entity.ItemType;
import com.searchjob.payment.entity.Order;
import com.searchjob.payment.entity.OrderStatus;
import com.searchjob.payment.entity.OutboxEvent;
import com.searchjob.payment.entity.Refund;
import com.searchjob.payment.entity.RefundSource;
import com.searchjob.payment.entity.RefundStatus;
import com.searchjob.payment.entity.Transaction;
import com.searchjob.payment.entity.TransactionStatus;
import com.searchjob.payment.exception.InvalidOrderStateException;
import com.searchjob.payment.exception.PaymentException;
import com.searchjob.payment.exception.PaymentGatewayException;
import com.searchjob.payment.gateway.PaymentGatewayPort;
import com.searchjob.payment.gateway.PaymentGatewayRegistry;
import com.searchjob.payment.gateway.PaymentLinkCommand;
import com.searchjob.payment.gateway.PaymentLinkResult;
import com.searchjob.payment.gateway.PaymentWebhookNotification;
import com.searchjob.payment.gateway.RefundCommand;
import com.searchjob.payment.gateway.RefundResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RefundServiceTest {

    private InMemoryOrderPort orderPort;
    private InMemoryTransactionPort txnPort;
    private InMemoryRefundPort refundPort;
    private InMemoryOutboxPort outboxPort;
    private FakeRefundGateway momoGateway;
    private FakeRefundGateway vietqrGateway;
    private RefundService refundService;

    @BeforeEach
    void setUp() {
        orderPort = new InMemoryOrderPort();
        txnPort = new InMemoryTransactionPort();
        refundPort = new InMemoryRefundPort();
        outboxPort = new InMemoryOutboxPort();
        momoGateway = new FakeRefundGateway("MOMO", false, false);
        vietqrGateway = new FakeRefundGateway("VIETQR", true, false);
        refundService = new RefundService(
                orderPort,
                txnPort,
                refundPort,
                outboxPort,
                new PaymentGatewayRegistry(List.of(momoGateway, vietqrGateway)),
                new ObjectMapper().findAndRegisterModules()
        );
    }

    @Test
    @DisplayName("admin refund via MoMo marks order REFUNDED, writes refund transaction and payment.refunded outbox")
    void should_complete_refund_immediately_for_momo() {
        Order order = savePaidOrder("MOMO");
        UUID adminId = UUID.randomUUID();

        RefundResponse response = refundService.refundOrderByAdmin(
                order.getId(), adminId, new RefundRequest(null, "Hỗ trợ hoàn tiền theo yêu cầu"));

        assertThat(response.status()).isEqualTo(RefundStatus.COMPLETED);
        assertThat(response.source()).isEqualTo(RefundSource.ADMIN_API);
        assertThat(orderPort.orders.get(order.getId()).getStatus()).isEqualTo(OrderStatus.REFUNDED);
        assertThat(txnPort.transactions).anyMatch(tx -> tx.getStatus() == TransactionStatus.REFUNDED);
        assertThat(outboxPort.events).extracting(OutboxEvent::getEventType).containsExactly("payment.refunded");
    }

    @Test
    @DisplayName("admin refund via VietQR sets order REFUND_PENDING and allows manual completion")
    void should_require_manual_refund_for_vietqr_and_complete_when_confirmed() {
        Order order = savePaidOrder("VIETQR");
        UUID adminId = UUID.randomUUID();

        RefundResponse pending = refundService.refundOrderByAdmin(
                order.getId(), adminId, new RefundRequest(BigDecimal.valueOf(499000), "Hoàn tiền VietQR"));

        assertThat(pending.status()).isEqualTo(RefundStatus.MANUAL_REQUIRED);
        assertThat(orderPort.orders.get(order.getId()).getStatus()).isEqualTo(OrderStatus.REFUND_PENDING);
        assertThat(outboxPort.events).extracting(OutboxEvent::getEventType).containsExactly("payment.refund_requested");

        RefundResponse completed = refundService.completeManualRefund(
                order.getId(), adminId, new CompleteManualRefundRequest("FT263310001", "Đã chuyển khoản"));

        assertThat(completed.status()).isEqualTo(RefundStatus.COMPLETED);
        assertThat(completed.providerRefundId()).isEqualTo("FT263310001");
        assertThat(orderPort.orders.get(order.getId()).getStatus()).isEqualTo(OrderStatus.REFUNDED);
        assertThat(outboxPort.events).extracting(OutboxEvent::getEventType)
                .containsExactly("payment.refund_requested", "payment.refunded");
    }

    @Test
    @DisplayName("should reject refund when order is not PAID or amount mismatches")
    void should_validate_order_state_and_amount() {
        Order pending = savePaidOrder("MOMO");
        pending.setStatus(OrderStatus.PENDING);
        orderPort.saveOrder(pending);

        assertThatThrownBy(() -> refundService.refundOrderByAdmin(
                pending.getId(), UUID.randomUUID(), new RefundRequest(null, "Cancel")))
                .isInstanceOf(InvalidOrderStateException.class);

        Order paid = savePaidOrder("MOMO");
        assertThatThrownBy(() -> refundService.refundOrderByAdmin(
                paid.getId(), UUID.randomUUID(), new RefundRequest(BigDecimal.valueOf(100000), "Partial")))
                .isInstanceOf(PaymentException.class)
                .hasFieldOrPropertyWithValue("errorCode", "REFUND_AMOUNT_MISMATCH");
    }

    @Test
    @DisplayName("Saga compensation automatically refunds PAID order and ignores duplicate events")
    void should_compensate_failed_subscription_idempotently() {
        Order order = savePaidOrder("MOMO");

        refundService.compensateFailedSubscription(order.getId(), order.getOrderCode(), "PLAN_NOT_FOUND");
        refundService.compensateFailedSubscription(order.getId(), order.getOrderCode(), "PLAN_NOT_FOUND");

        assertThat(orderPort.orders.get(order.getId()).getStatus()).isEqualTo(OrderStatus.REFUNDED);
        assertThat(refundPort.refunds.values()).hasSize(1);
        assertThat(refundPort.refunds.values().iterator().next().getSource()).isEqualTo(RefundSource.SAGA_COMPENSATION);
        assertThat(momoGateway.refundCalls).isEqualTo(1);
    }

    @Test
    @DisplayName("Saga compensation falls back to REFUND_PENDING when gateway refund throws exception")
    void should_mark_refund_pending_when_gateway_fails_during_saga() {
        Order order = savePaidOrder("MOMO");
        momoGateway.shouldThrow = true;

        refundService.compensateFailedSubscription(order.getId(), order.getOrderCode(), "PLAN_NOT_FOUND");

        assertThat(orderPort.orders.get(order.getId()).getStatus()).isEqualTo(OrderStatus.REFUND_PENDING);
        Refund recorded = refundPort.refunds.values().iterator().next();
        assertThat(recorded.getStatus()).isEqualTo(RefundStatus.FAILED);
        assertThat(outboxPort.events).extracting(OutboxEvent::getEventType).containsExactly("payment.refund_requested");
    }

    private Order savePaidOrder(String provider) {
        UUID orderId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Order order = new Order(
                orderId,
                System.nanoTime() % 1_000_000_000L,
                userId,
                ItemType.SUBSCRIPTION,
                "BASIC",
                BigDecimal.valueOf(499000),
                "VND",
                "Gói Basic",
                OrderStatus.PAID,
                "https://pay.test",
                "qr",
                Instant.now().plusSeconds(900)
        );
        order.setPaymentProvider(provider);
        orderPort.saveOrder(order);

        Transaction txn = new Transaction(
                UUID.randomUUID(),
                order,
                provider,
                "987654",
                order.getOrderCode().toString(),
                order.getAmount(),
                "VND",
                TransactionStatus.SUCCESS,
                "{}"
        );
        txnPort.saveTransaction(txn);
        return order;
    }

    private static class FakeRefundGateway implements PaymentGatewayPort {
        private final String name;
        private final boolean manualRequired;
        boolean shouldThrow;
        int refundCalls = 0;

        FakeRefundGateway(String name, boolean manualRequired, boolean shouldThrow) {
            this.name = name;
            this.manualRequired = manualRequired;
            this.shouldThrow = shouldThrow;
        }

        @Override public PaymentLinkResult createPaymentLink(PaymentLinkCommand command) { throw new UnsupportedOperationException(); }
        @Override public PaymentWebhookNotification parseAndVerifyWebhook(String rawPayload) { throw new UnsupportedOperationException(); }
        @Override public PaymentLinkResult getPaymentLinkInfo(Long orderCode) { throw new UnsupportedOperationException(); }
        @Override public boolean cancelPaymentLink(Long orderCode, String cancellationReason) { return true; }
        @Override public String getProviderName() { return name; }

        @Override
        public RefundResult refundPayment(RefundCommand command) {
            refundCalls++;
            if (shouldThrow) {
                throw new PaymentGatewayException("Gateway timeout");
            }
            if (manualRequired) {
                return RefundResult.manualRequired("MANUAL-" + command.orderCode(), "Requires manual transfer");
            }
            return RefundResult.completed("GW-REF-" + command.orderCode(), "Success", "{\"resultCode\":0}");
        }
    }

    private static class InMemoryOrderPort implements OrderPersistencePort {
        final Map<UUID, Order> orders = new HashMap<>();

        @Override public Optional<Order> findByOrderCode(Long orderCode) { return orders.values().stream().filter(o -> o.getOrderCode().equals(orderCode)).findFirst(); }
        @Override public Optional<Order> findByOrderCodeWithLock(Long orderCode) { return findByOrderCode(orderCode); }
        @Override public Optional<Order> findByIdWithLock(UUID id) { return Optional.ofNullable(orders.get(id)); }
        @Override public Optional<Order> findOrderById(UUID id) { return Optional.ofNullable(orders.get(id)); }
        @Override public Order saveOrder(Order order) { orders.put(order.getId(), order); return order; }
        @Override public List<Order> findByUserIdOrderByCreatedAtDesc(UUID userId) { return List.of(); }
        @Override public Page<Order> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable) { return Page.empty(); }
        @Override public Page<Order> findByUserIdAndStatusOrderByCreatedAtDesc(UUID userId, OrderStatus status, Pageable pageable) { return Page.empty(); }
        @Override public List<Order> findExpiredOrders(OrderStatus status, Instant now) { return List.of(); }
        @Override public Page<Order> findAllOrders(OrderStatus status, UUID userId, String paymentProvider, Pageable pageable) { return Page.empty(); }
        @Override public long countOrders() { return orders.size(); }
        @Override public long countOrdersByStatus(OrderStatus status) { return 0; }
        @Override public BigDecimal sumAmountByStatus(OrderStatus status) { return BigDecimal.ZERO; }
        @Override public List<Object[]> sumRevenueByProvider() { return List.of(); }
    }

    private static class InMemoryTransactionPort implements TransactionPersistencePort {
        final List<Transaction> transactions = new ArrayList<>();

        @Override public Optional<Transaction> findByProviderAndProviderTxnId(String provider, String providerTxnId) { return Optional.empty(); }
        @Override public Transaction saveTransaction(Transaction transaction) { transactions.add(transaction); return transaction; }
        @Override public List<Transaction> findByOrderIdOrderByCreatedAtDesc(UUID orderId) {
            return transactions.stream().filter(t -> t.getOrder().getId().equals(orderId)).toList();
        }
    }

    private static class InMemoryRefundPort implements RefundPersistencePort {
        final Map<UUID, Refund> refunds = new HashMap<>();

        @Override public Refund saveRefund(Refund refund) {
            if (refund.getId() == null) refund.setId(UUID.randomUUID());
            refunds.put(refund.getId(), refund);
            return refund;
        }
        @Override public Optional<Refund> findRefundById(UUID id) { return Optional.ofNullable(refunds.get(id)); }
        @Override public List<Refund> findRefundsByOrderId(UUID orderId) {
            return refunds.values().stream().filter(r -> r.getOrder().getId().equals(orderId)).toList();
        }
        @Override public Optional<Refund> findLatestRefundByOrderId(UUID orderId) {
            return findRefundsByOrderId(orderId).stream().findFirst();
        }
        @Override public boolean existsRefundByOrderIdAndSource(UUID orderId, RefundSource source) {
            return refunds.values().stream().anyMatch(r -> r.getOrder().getId().equals(orderId) && r.getSource() == source);
        }
        @Override public Page<Refund> findAllRefunds(RefundStatus status, Pageable pageable) {
            List<Refund> filtered = refunds.values().stream()
                    .filter(r -> status == null || r.getStatus() == status)
                    .toList();
            return new PageImpl<>(filtered, pageable, filtered.size());
        }
    }

    private static class InMemoryOutboxPort implements OutboxPersistencePort {
        final List<OutboxEvent> events = new ArrayList<>();
        @Override public List<OutboxEvent> findUnpublishedEvents() { return events; }
        @Override public Optional<OutboxEvent> findOutboxEventById(Long id) { return Optional.empty(); }
        @Override public OutboxEvent saveOutboxEvent(OutboxEvent event) { events.add(event); return event; }
    }
}
