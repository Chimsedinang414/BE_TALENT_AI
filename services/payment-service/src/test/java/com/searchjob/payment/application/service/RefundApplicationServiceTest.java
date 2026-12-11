package com.searchjob.payment.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.adapter.out.gateway.PaymentGatewayRegistry;
import com.searchjob.payment.adapter.out.messaging.JacksonEventPayloadSerializerAdapter;
import com.searchjob.payment.application.port.in.CompleteManualRefundCommand;
import com.searchjob.payment.application.port.in.RefundOrderCommand;
import com.searchjob.payment.application.port.out.OrderPersistencePort;
import com.searchjob.payment.application.port.out.OutboxPersistencePort;
import com.searchjob.payment.application.port.out.PaymentGatewayPort;
import com.searchjob.payment.application.port.out.RefundPersistencePort;
import com.searchjob.payment.application.port.out.TransactionPersistencePort;
import com.searchjob.payment.application.port.out.TransactionPort;
import com.searchjob.payment.domain.exception.InvalidOrderStateException;
import com.searchjob.payment.domain.exception.PaymentException;
import com.searchjob.payment.domain.exception.PaymentGatewayException;
import com.searchjob.payment.domain.model.ItemType;
import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import com.searchjob.payment.domain.model.OutboxEvent;
import com.searchjob.payment.domain.model.PageQuery;
import com.searchjob.payment.domain.model.PagedResult;
import com.searchjob.payment.domain.model.PaymentLinkCommand;
import com.searchjob.payment.domain.model.PaymentLinkResult;
import com.searchjob.payment.domain.model.PaymentWebhookNotification;
import com.searchjob.payment.domain.model.Refund;
import com.searchjob.payment.domain.model.RefundCommand;
import com.searchjob.payment.domain.model.RefundResult;
import com.searchjob.payment.domain.model.RefundSource;
import com.searchjob.payment.domain.model.RefundStatus;
import com.searchjob.payment.domain.model.Transaction;
import com.searchjob.payment.domain.model.TransactionStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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

class RefundApplicationServiceTest {

    private InMemoryOrderPort orderPort;
    private InMemoryTransactionPort txnPort;
    private InMemoryRefundPort refundPort;
    private InMemoryOutboxPort outboxPort;
    private FakeRefundGateway momoGateway;
    private FakeRefundGateway vnpayManualGateway;
    private RefundApplicationService refundService;

    @BeforeEach
    void setUp() {
        orderPort = new InMemoryOrderPort();
        txnPort = new InMemoryTransactionPort();
        refundPort = new InMemoryRefundPort();
        outboxPort = new InMemoryOutboxPort();
        momoGateway = new FakeRefundGateway("MOMO", false, false);
        vnpayManualGateway = new FakeRefundGateway("VNPAY", true, false);
        refundService = new RefundApplicationService(
                orderPort,
                txnPort,
                refundPort,
                outboxPort,
                new PaymentGatewayRegistry(List.of(momoGateway, vnpayManualGateway)),
                new JacksonEventPayloadSerializerAdapter(new ObjectMapper().findAndRegisterModules()),
                TransactionPort.direct()
        );
    }

    @Test
    @DisplayName("admin refund via MoMo marks order REFUNDED, writes refund transaction and payment.refunded outbox")
    void should_complete_refund_immediately_for_momo() {
        Order order = savePaidOrder("MOMO");
        UUID adminId = UUID.randomUUID();

        Refund refund = refundService.refundOrderByAdmin(
                new RefundOrderCommand(order.getId(), adminId, null, "Hỗ trợ hoàn tiền theo yêu cầu"));

        assertThat(refund.getStatus()).isEqualTo(RefundStatus.COMPLETED);
        assertThat(refund.getSource()).isEqualTo(RefundSource.ADMIN_API);
        assertThat(orderPort.orders.get(order.getId()).getStatus()).isEqualTo(OrderStatus.REFUNDED);
        assertThat(txnPort.transactions).anyMatch(tx -> tx.getStatus() == TransactionStatus.REFUNDED);
        assertThat(outboxPort.events).extracting(OutboxEvent::getEventType).containsExactly("payment.refunded");
    }

    @Test
    @DisplayName("admin refund sets order REFUND_PENDING when gateway requires manual transfer and allows manual completion")
    void should_require_manual_refund_and_complete_when_confirmed() {
        Order order = savePaidOrder("VNPAY");
        UUID adminId = UUID.randomUUID();

        Refund pending = refundService.refundOrderByAdmin(
                new RefundOrderCommand(order.getId(), adminId, BigDecimal.valueOf(499000), "Hoàn tiền VNPAY"));

        assertThat(pending.getStatus()).isEqualTo(RefundStatus.MANUAL_REQUIRED);
        assertThat(orderPort.orders.get(order.getId()).getStatus()).isEqualTo(OrderStatus.REFUND_PENDING);
        assertThat(outboxPort.events).extracting(OutboxEvent::getEventType).containsExactly("payment.refund_requested");

        Refund completed = refundService.completeManualRefund(
                new CompleteManualRefundCommand(order.getId(), adminId, "FT263310001", "Đã chuyển khoản"));

        assertThat(completed.getStatus()).isEqualTo(RefundStatus.COMPLETED);
        assertThat(completed.getProviderRefundId()).isEqualTo("FT263310001");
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
                new RefundOrderCommand(pending.getId(), UUID.randomUUID(), null, "Cancel")))
                .isInstanceOf(InvalidOrderStateException.class);

        Order paid = savePaidOrder("MOMO");
        assertThatThrownBy(() -> refundService.refundOrderByAdmin(
                new RefundOrderCommand(paid.getId(), UUID.randomUUID(), BigDecimal.valueOf(100000), "Partial")))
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
        Order order = new Order(
                orderId,
                System.nanoTime() % 1_000_000_000L,
                UUID.randomUUID(),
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
                order.getId(),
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

        @Override public Optional<Order> findByOrderCode(Long orderCode) {
            return orders.values().stream().filter(o -> o.getOrderCode().equals(orderCode)).findFirst();
        }
        @Override public Optional<Order> findByOrderCodeWithLock(Long orderCode) { return findByOrderCode(orderCode); }
        @Override public Optional<Order> findByIdWithLock(UUID id) { return Optional.ofNullable(orders.get(id)); }
        @Override public Optional<Order> findOrderById(UUID id) { return Optional.ofNullable(orders.get(id)); }
        @Override public Order saveOrder(Order order) { orders.put(order.getId(), order); return order; }
        @Override public List<Order> findByUserIdOrderByCreatedAtDesc(UUID userId) { return List.of(); }
        @Override public PagedResult<Order> findByUserIdOrderByCreatedAtDesc(UUID userId, PageQuery pageQuery) { return PagedResult.empty(pageQuery); }
        @Override public PagedResult<Order> findByUserIdAndStatusOrderByCreatedAtDesc(UUID userId, OrderStatus status, PageQuery pageQuery) { return PagedResult.empty(pageQuery); }
        @Override public List<Order> findExpiredOrders(OrderStatus status, Instant now) { return List.of(); }
        @Override public PagedResult<Order> findAllOrders(OrderStatus status, UUID userId, String paymentProvider, PageQuery pageQuery) { return PagedResult.empty(pageQuery); }
        @Override public long countOrders() { return orders.size(); }
        @Override public long countOrdersByStatus(OrderStatus status) { return 0; }
        @Override public BigDecimal sumAmountByStatus(OrderStatus status) { return BigDecimal.ZERO; }
        @Override public Map<String, BigDecimal> sumRevenueByProvider() { return Map.of(); }
    }

    private static class InMemoryTransactionPort implements TransactionPersistencePort {
        final List<Transaction> transactions = new ArrayList<>();

        @Override public Optional<Transaction> findByProviderAndProviderTxnId(String provider, String providerTxnId) { return Optional.empty(); }
        @Override public Transaction saveTransaction(Transaction transaction) { transactions.add(transaction); return transaction; }
        @Override public List<Transaction> findByOrderIdOrderByCreatedAtDesc(UUID orderId) {
            return transactions.stream().filter(t -> t.getOrderId().equals(orderId)).toList();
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
            return refunds.values().stream().filter(r -> r.getOrderId().equals(orderId)).toList();
        }
        @Override public Optional<Refund> findLatestRefundByOrderId(UUID orderId) {
            return findRefundsByOrderId(orderId).stream().findFirst();
        }
        @Override public boolean existsRefundByOrderIdAndSource(UUID orderId, RefundSource source) {
            return refunds.values().stream().anyMatch(r -> r.getOrderId().equals(orderId) && r.getSource() == source);
        }
        @Override public PagedResult<Refund> findAllRefunds(RefundStatus status, PageQuery pageQuery) {
            List<Refund> filtered = refunds.values().stream()
                    .filter(r -> status == null || r.getStatus() == status)
                    .toList();
            return new PagedResult<>(filtered, pageQuery.page(), pageQuery.size(), filtered.size(), 1);
        }
    }

    private static class InMemoryOutboxPort implements OutboxPersistencePort {
        final List<OutboxEvent> events = new ArrayList<>();
        @Override public List<OutboxEvent> findUnpublishedEvents() { return events; }
        @Override public Optional<OutboxEvent> findOutboxEventById(Long id) { return Optional.empty(); }
        @Override public OutboxEvent saveOutboxEvent(OutboxEvent event) { events.add(event); return event; }
    }
}
