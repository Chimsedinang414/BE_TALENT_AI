package com.searchjob.payment.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.adapter.out.gateway.PaymentGatewayRegistry;
import com.searchjob.payment.adapter.out.gateway.PaymentSignatureUtils;
import com.searchjob.payment.adapter.out.gateway.casso.CassoAdapter;
import com.searchjob.payment.adapter.out.gateway.vietqr.VietQrAdapter;
import com.searchjob.payment.adapter.out.messaging.JacksonEventPayloadSerializerAdapter;
import com.searchjob.payment.config.CassoProperties;
import com.searchjob.payment.config.VietQrProperties;
import com.searchjob.payment.application.port.out.OrderPersistencePort;
import com.searchjob.payment.application.port.out.OutboxPersistencePort;
import com.searchjob.payment.application.port.out.PaymentGatewayPort;
import com.searchjob.payment.application.port.out.TransactionPersistencePort;
import com.searchjob.payment.application.port.out.TransactionPort;
import com.searchjob.payment.application.port.out.WebhookAuditPersistencePort;
import com.searchjob.payment.domain.exception.AmountMismatchException;
import com.searchjob.payment.domain.exception.InvalidSignatureException;
import com.searchjob.payment.domain.exception.PaymentGatewayException;
import com.searchjob.payment.domain.exception.WebhookSecurityException;
import com.searchjob.payment.domain.model.ItemType;
import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import com.searchjob.payment.domain.model.OutboxEvent;
import com.searchjob.payment.domain.model.PageQuery;
import com.searchjob.payment.domain.model.PagedResult;
import com.searchjob.payment.domain.model.PaymentLinkCommand;
import com.searchjob.payment.domain.model.PaymentLinkResult;
import com.searchjob.payment.domain.model.PaymentWebhookNotification;
import com.searchjob.payment.domain.model.Transaction;
import com.searchjob.payment.domain.model.TransactionStatus;
import com.searchjob.payment.domain.model.WebhookAuditLog;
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

class PaymentWebhookApplicationServiceTest {

    private InMemoryOrderPort orderRepo;
    private InMemoryTransactionPort transactionRepo;
    private InMemoryOutboxPort outboxRepo;
    private InMemoryWebhookAuditPort webhookLogRepo;
    private FakeGateway paymentGateway;
    private PaymentWebhookApplicationService paymentWebhookService;

    @BeforeEach
    void setUp() {
        orderRepo = new InMemoryOrderPort();
        transactionRepo = new InMemoryTransactionPort();
        outboxRepo = new InMemoryOutboxPort();
        webhookLogRepo = new InMemoryWebhookAuditPort();
        paymentGateway = new FakeGateway();

        paymentWebhookService = new PaymentWebhookApplicationService(
                orderRepo,
                transactionRepo,
                outboxRepo,
                new WebhookAuditApplicationService(webhookLogRepo, TransactionPort.direct()),
                new PaymentGatewayRegistry(List.of(paymentGateway)),
                new JacksonEventPayloadSerializerAdapter(new ObjectMapper().findAndRegisterModules()),
                TransactionPort.direct()
        );
    }

    @Test
    @DisplayName("should throw InvalidSignatureException when webhook signature does not match")
    void should_throw_invalid_signature_exception_when_signature_is_invalid() {
        paymentGateway.signatureValid = false;
        String payload = """
                {
                    "orderCode": 123456,
                    "amount": 100000,
                    "reference": "REF-001",
                    "code": "00",
                    "signature": "invalid-sig"
                }
                """;

        assertThatThrownBy(() -> paymentWebhookService.processWebhook("VIETQR", payload, "{}", "127.0.0.1"))
                .isInstanceOf(InvalidSignatureException.class);

        assertThat(webhookLogRepo.logs).hasSize(1);
        assertThat(webhookLogRepo.logs.get(0).isSignatureValid()).isFalse();
        assertThat(orderRepo.orders).isEmpty();
        assertThat(outboxRepo.events).isEmpty();
    }

    @Test
    @DisplayName("should process successful payment webhook and record transaction and outbox event")
    void should_process_successful_payment_webhook_and_record_transaction_and_outbox() {
        long orderCode = 123456L;
        String payload = """
                {
                    "orderCode": 123456,
                    "amount": 100000,
                    "reference": "REF-TXN-001",
                    "code": "00",
                    "signature": "valid-sig"
                }
                """;

        UUID orderId = UUID.randomUUID();
        Order order = new Order(
                orderId, orderCode, UUID.randomUUID(), ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(100000), "VND", "Test", OrderStatus.PENDING,
                "http://pay", "qr", Instant.now().plusSeconds(600));
        order.setPaymentProvider("VIETQR");
        orderRepo.saveOrder(order);

        paymentWebhookService.processWebhook("VIETQR", payload, "{}", "127.0.0.1");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(transactionRepo.transactions).hasSize(1);
        Transaction txn = transactionRepo.transactions.get(0);
        assertThat(txn.getStatus()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(txn.getProviderTxnId()).isEqualTo("REF-TXN-001");

        assertThat(outboxRepo.events).hasSize(1);
        OutboxEvent outbox = outboxRepo.events.get(0);
        assertThat(outbox.getEventType()).isEqualTo("payment.completed");
        assertThat(outbox.getAggregateType()).isEqualTo("Order");
        assertThat(outbox.getPayload()).contains(orderId.toString());
    }

    @Test
    @DisplayName("processes a signed Casso transfer for an existing VietQR order")
    void should_process_casso_transfer_for_vietqr_order() throws Exception {
        long orderCode = 1729482103948L;
        UUID orderId = UUID.randomUUID();
        Order order = new Order(
                orderId, orderCode, UUID.randomUUID(), ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(100000), "VND", "Test", OrderStatus.PENDING,
                "http://pay", "qr", Instant.now().plusSeconds(600));
        order.setPaymentProvider("VIETQR");
        orderRepo.saveOrder(order);

        String payload = """
                {"error":0,"data":{"id":6785,"reference":"BANK-REF-01","description":"DH1729482103948","amount":100000,"accountNumber":"0123456789"}}
                """;
        long timestamp = System.currentTimeMillis();
        String canonicalPayload = """
                {"data":{"accountNumber":"0123456789","amount":100000,"description":"DH1729482103948","id":6785,"reference":"BANK-REF-01"},"error":0}
                """.trim();
        String signature = PaymentSignatureUtils.hmacSha512(
                timestamp + "." + canonicalPayload, "casso-test-signing-key");
        String headers = new ObjectMapper().writeValueAsString(
                Map.of("X-Casso-Signature", "t=" + timestamp + ",v1=" + signature));

        CassoProperties cassoProperties = new CassoProperties();
        cassoProperties.setWebhookSecret("casso-test-signing-key");
        VietQrProperties vietQrProperties = new VietQrProperties();
        CassoAdapter cassoAdapter = new CassoAdapter(
                cassoProperties,
                new VietQrAdapter(vietQrProperties, new ObjectMapper().findAndRegisterModules()),
                vietQrProperties,
                new ObjectMapper().findAndRegisterModules());
        PaymentWebhookApplicationService cassoWebhookService = new PaymentWebhookApplicationService(
                orderRepo,
                transactionRepo,
                outboxRepo,
                new WebhookAuditApplicationService(webhookLogRepo, TransactionPort.direct()),
                new PaymentGatewayRegistry(List.of(paymentGateway, cassoAdapter)),
                new JacksonEventPayloadSerializerAdapter(new ObjectMapper().findAndRegisterModules()),
                TransactionPort.direct()
        );

        cassoWebhookService.processWebhook("CASSO", payload, headers, "127.0.0.1");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(transactionRepo.transactions).hasSize(1);
        assertThat(transactionRepo.transactions.get(0).getProvider()).isEqualTo("CASSO");
        assertThat(transactionRepo.transactions.get(0).getProviderTxnId()).isEqualTo("CASSO-6785");
        assertThat(outboxRepo.events).hasSize(1);
        assertThat(outboxRepo.events.get(0).getEventType()).isEqualTo("payment.completed");
    }

    @Test
    @DisplayName("should ignore duplicate webhook when order is already marked as PAID")
    void should_ignore_duplicate_webhook_when_order_is_already_paid() {
        String payload = """
                {
                    "orderCode": 123456,
                    "amount": 100000,
                    "reference": "REF-TXN-001",
                    "code": "00",
                    "signature": "valid-sig"
                }
                """;

        Order order = new Order(
                UUID.randomUUID(), 123456L, UUID.randomUUID(), ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(100000), "VND", "Test", OrderStatus.PAID,
                "http://pay", "qr", Instant.now().plusSeconds(600));
        order.setPaymentProvider("VIETQR");
        orderRepo.saveOrder(order);

        paymentWebhookService.processWebhook("VIETQR", payload, "{}", "127.0.0.1");

        assertThat(transactionRepo.transactions).isEmpty();
        assertThat(outboxRepo.events).isEmpty();
    }

    @Test
    @DisplayName("should record failed payment and save PaymentFailedEvent into Outbox when code is not 00")
    void should_record_failed_payment_when_code_is_not_00() {
        String payload = """
                {
                    "orderCode": 123456,
                    "amount": 100000,
                    "reference": "REF-TXN-002",
                    "code": "01",
                    "signature": "valid-sig"
                }
                """;

        paymentGateway.nextSuccessful = false;
        Order order = new Order(
                UUID.randomUUID(), 123456L, UUID.randomUUID(), ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(100000), "VND", "Test", OrderStatus.PENDING,
                "http://pay", "qr", Instant.now().plusSeconds(600));
        order.setPaymentProvider("VIETQR");
        orderRepo.saveOrder(order);

        paymentWebhookService.processWebhook("VIETQR", payload, "{}", "127.0.0.1");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.FAILED);
        assertThat(transactionRepo.transactions).hasSize(1);
        assertThat(transactionRepo.transactions.get(0).getStatus()).isEqualTo(TransactionStatus.FAILED);
        assertThat(outboxRepo.events).hasSize(1);
        assertThat(outboxRepo.events.get(0).getEventType()).isEqualTo("payment.failed");
        assertThat(outboxRepo.events.get(0).getPayload()).contains(order.getId().toString());
    }

    @Test
    @DisplayName("should reject a signed webhook whose amount differs from the order")
    void should_reject_webhook_with_mismatched_amount() {
        String payload = """
                {
                    "orderCode": 123456,
                    "amount": 100000,
                    "reference": "REF-TXN-003",
                    "code": "00",
                    "signature": "valid-sig"
                }
                """;

        Order order = new Order(
                UUID.randomUUID(), 123456L, UUID.randomUUID(), ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(200000), "VND", "Test", OrderStatus.PENDING,
                "http://pay", "qr", Instant.now().plusSeconds(600));
        order.setPaymentProvider("VIETQR");
        orderRepo.saveOrder(order);

        assertThatThrownBy(() -> paymentWebhookService.processWebhook("VIETQR", payload, "{}", "127.0.0.1"))
                .isInstanceOf(AmountMismatchException.class)
                .hasMessageContaining("amount does not match");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(transactionRepo.transactions).isEmpty();
        assertThat(outboxRepo.events).isEmpty();
    }

    @Test
    @DisplayName("should mark EXPIRED order as REFUND_PENDING without activating when late payment arrives")
    void should_mark_refund_pending_and_not_emit_completed_when_payment_arrives_after_expired() {
        String payload = """
                {
                    "orderCode": 123456,
                    "amount": 100000,
                    "reference": "REF-TXN-LATE-001",
                    "code": "00",
                    "signature": "valid-sig"
                }
                """;

        Order order = new Order(
                UUID.randomUUID(), 123456L, UUID.randomUUID(), ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(100000), "VND", "Test", OrderStatus.EXPIRED,
                "http://pay", "qr", Instant.now().minusSeconds(1200));
        order.setPaymentProvider("VIETQR");
        orderRepo.saveOrder(order);

        paymentWebhookService.processWebhook("VIETQR", payload, "{}", "127.0.0.1");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.REFUND_PENDING);
        assertThat(transactionRepo.transactions).hasSize(1);
        assertThat(transactionRepo.transactions.get(0).getRawResponse()).contains("LATE_PAYMENT_AFTER_EXPIRED");
        assertThat(outboxRepo.events).isEmpty();
    }

    @Test
    @DisplayName("should reject webhook when providerOrderId mismatches stored order reference")
    void should_reject_when_provider_order_id_mismatches() {
        String payload = """
                {
                    "orderCode": 123456,
                    "amount": 100000,
                    "reference": "REF-TXN-001",
                    "code": "00",
                    "signature": "valid-sig"
                }
                """;

        Order order = new Order(
                UUID.randomUUID(), 123456L, UUID.randomUUID(), ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(100000), "VND", "Test", OrderStatus.PENDING,
                "http://pay", "qr", Instant.now().plusSeconds(600));
        order.setPaymentProvider("VIETQR");
        order.setProviderOrderId("expected-different-link");
        orderRepo.saveOrder(order);

        assertThatThrownBy(() -> paymentWebhookService.processWebhook("VIETQR", payload, "{}", "127.0.0.1"))
                .isInstanceOf(PaymentGatewayException.class)
                .hasMessageContaining("providerOrderId does not match");
    }

    @Test
    @DisplayName("should enforce IP allowlist and replay timestamp window when configured")
    void should_enforce_ip_allowlist_and_replay_window() {
        PaymentWebhookApplicationService strictService = new PaymentWebhookApplicationService(
                orderRepo,
                transactionRepo,
                outboxRepo,
                new WebhookAuditApplicationService(webhookLogRepo, TransactionPort.direct()),
                new PaymentGatewayRegistry(List.of(new FakeGateway() {
                    @Override public PaymentWebhookNotification parseAndVerifyWebhook(String rawPayload) {
                        return new PaymentWebhookNotification(
                                123456L, BigDecimal.valueOf(100000), "REF-REPLAY", "link-1",
                                true, Instant.now().minusSeconds(1200));
                    }
                })),
                new JacksonEventPayloadSerializerAdapter(new ObjectMapper().findAndRegisterModules()),
                TransactionPort.direct(),
                java.util.Set.of("10.10.10.10"),
                300L,
                300L
        );

        assertThatThrownBy(() -> strictService.processWebhook("VIETQR", "{}", "{}", "192.168.1.99"))
                .isInstanceOf(WebhookSecurityException.class);

        assertThatThrownBy(() -> strictService.processWebhook("VIETQR", "{}", "{}", "10.10.10.10"))
                .isInstanceOf(InvalidSignatureException.class)
                .hasMessageContaining("replay tolerance window");
    }

    @Test
    @DisplayName("should match provider aliases such as BANK and VIETQR successfully")
    void should_match_provider_aliases_such_as_BANK_and_VIETQR() {
        String payload = """
                {
                    "orderCode": 123456,
                    "amount": 100000,
                    "reference": "REF-TXN-ALIAS",
                    "code": "00",
                    "signature": "valid-sig"
                }
                """;

        Order order = new Order(
                UUID.randomUUID(), 123456L, UUID.randomUUID(), ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(100000), "VND", "Test", OrderStatus.PENDING,
                "http://pay", "qr", Instant.now().plusSeconds(600));
        order.setPaymentProvider("BANK");
        orderRepo.saveOrder(order);

        paymentWebhookService.processWebhook("VIETQR", payload, "{}", "127.0.0.1");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(transactionRepo.transactions).hasSize(1);
        assertThat(outboxRepo.events).hasSize(1);
    }

    @Test
    @DisplayName("should reject webhook when provider does not match order provider")
    void should_reject_when_provider_does_not_match_order_provider() {
        String payload = """
                {
                    "orderCode": 123456,
                    "amount": 100000,
                    "reference": "REF-TXN-MISMATCH",
                    "code": "00",
                    "signature": "valid-sig"
                }
                """;

        Order order = new Order(
                UUID.randomUUID(), 123456L, UUID.randomUUID(), ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(100000), "VND", "Test", OrderStatus.PENDING,
                "http://pay", "qr", Instant.now().plusSeconds(600));
        order.setPaymentProvider("MOMO");
        orderRepo.saveOrder(order);

        assertThatThrownBy(() -> paymentWebhookService.processWebhook("VIETQR", payload, "{}", "127.0.0.1"))
                .isInstanceOf(PaymentGatewayException.class)
                .hasMessageContaining("Webhook provider does not match the order payment provider");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(transactionRepo.transactions).isEmpty();
        assertThat(outboxRepo.events).isEmpty();
    }

    private static class InMemoryOrderPort implements OrderPersistencePort {
        final Map<UUID, Order> orders = new HashMap<>();

        @Override public Optional<Order> findByOrderCode(Long orderCode) {
            return orders.values().stream().filter(o -> o.getOrderCode().equals(orderCode)).findFirst();
        }
        @Override public Optional<Order> findByOrderCodeWithLock(Long orderCode) { return findByOrderCode(orderCode); }
        @Override public Optional<Order> findByIdWithLock(UUID id) { return findOrderById(id); }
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

        @Override public Optional<Transaction> findByProviderAndProviderTxnId(String provider, String providerTxnId) {
            return transactions.stream()
                    .filter(t -> t.getProvider().equals(provider) && t.getProviderTxnId().equals(providerTxnId))
                    .findFirst();
        }
        @Override public Transaction saveTransaction(Transaction transaction) { transactions.add(transaction); return transaction; }
        @Override public List<Transaction> findByOrderIdOrderByCreatedAtDesc(UUID orderId) {
            return transactions.stream().filter(t -> t.getOrderId().equals(orderId)).toList();
        }
    }

    private static class InMemoryOutboxPort implements OutboxPersistencePort {
        final List<OutboxEvent> events = new ArrayList<>();
        @Override public List<OutboxEvent> findUnpublishedEvents() {
            return events.stream().filter(e -> e.getPublishedAt() == null).toList();
        }
        @Override public Optional<OutboxEvent> findOutboxEventById(Long id) { return Optional.empty(); }
        @Override public OutboxEvent saveOutboxEvent(OutboxEvent event) { events.add(event); return event; }
    }

    private static class InMemoryWebhookAuditPort implements WebhookAuditPersistencePort {
        final List<WebhookAuditLog> logs = new ArrayList<>();
        @Override public WebhookAuditLog saveWebhookAudit(WebhookAuditLog log) { logs.add(log); return log; }
    }

    private static class FakeGateway implements PaymentGatewayPort {
        boolean signatureValid = true;
        boolean nextSuccessful = true;

        @Override public PaymentLinkResult createPaymentLink(PaymentLinkCommand command) {
            return new PaymentLinkResult(command.orderCode(), "http://pay", "qr", "link", "PENDING");
        }
        @Override public PaymentWebhookNotification parseAndVerifyWebhook(String rawPayload) {
            if (!signatureValid) {
                throw new InvalidSignatureException("Fake invalid signature");
            }
            long code = rawPayload.contains("123456") ? 123456L : 999999L;
            BigDecimal amt = rawPayload.contains("100000") ? BigDecimal.valueOf(100000) : BigDecimal.valueOf(200000);
            String ref = rawPayload.contains("REF-TXN-001") ? "REF-TXN-001" : "REF-TXN-002";
            return new PaymentWebhookNotification(code, amt, ref, "link-1", nextSuccessful);
        }
        @Override public PaymentLinkResult getPaymentLinkInfo(Long orderCode) {
            return new PaymentLinkResult(orderCode, "http://pay", "qr", "link", "PENDING");
        }
        @Override public boolean cancelPaymentLink(Long orderCode, String cancellationReason) { return true; }
        @Override public String getProviderName() { return "VIETQR"; }
    }
}
