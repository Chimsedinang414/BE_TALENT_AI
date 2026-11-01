package com.searchjob.payment.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.dto.request.PayOSWebhookData;
import com.searchjob.payment.dto.request.PayOSWebhookPayload;
import com.searchjob.payment.entity.ItemType;
import com.searchjob.payment.entity.Order;
import com.searchjob.payment.entity.OrderStatus;
import com.searchjob.payment.entity.OutboxEvent;
import com.searchjob.payment.entity.Transaction;
import com.searchjob.payment.entity.TransactionStatus;
import com.searchjob.payment.entity.WebhookLog;
import com.searchjob.payment.exception.InvalidSignatureException;
import com.searchjob.payment.exception.PaymentGatewayException;
import com.searchjob.payment.gateway.PaymentGatewayPort;
import com.searchjob.payment.gateway.PaymentLinkCommand;
import com.searchjob.payment.gateway.PaymentLinkResult;
import com.searchjob.payment.gateway.PaymentWebhookNotification;
import com.searchjob.payment.repository.OrderRepository;
import com.searchjob.payment.repository.OutboxRepository;
import com.searchjob.payment.repository.TransactionRepository;
import com.searchjob.payment.repository.WebhookLogRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Example;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.repository.query.FluentQuery;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentWebhookServiceTest {

    private FakeOrderRepo orderRepo;
    private FakeTransactionRepo transactionRepo;
    private FakeOutboxRepo outboxRepo;
    private FakeWebhookLogRepo webhookLogRepo;
    private FakeGateway paymentGateway;
    private PaymentWebhookService paymentWebhookService;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        orderRepo = new FakeOrderRepo();
        transactionRepo = new FakeTransactionRepo();
        outboxRepo = new FakeOutboxRepo();
        webhookLogRepo = new FakeWebhookLogRepo();
        paymentGateway = new FakeGateway();
        objectMapper = new ObjectMapper().findAndRegisterModules();

        paymentWebhookService = new PaymentWebhookService(
                orderRepo,
                transactionRepo,
                outboxRepo,
                webhookLogRepo,
                paymentGateway,
                objectMapper
        );
    }

    @Test
    @DisplayName("should throw InvalidSignatureException when webhook signature does not match")
    void should_throw_invalid_signature_exception_when_signature_is_invalid() {
        paymentGateway.signatureValid = false;

        PayOSWebhookData data = new PayOSWebhookData(
                123456L, 100000L, "Test", "123", "REF-001",
                "2026-11-01 10:00:00", "VND", "link-1", "00", "success",
                null, null, null, null, null, null
        );
        PayOSWebhookPayload payload = new PayOSWebhookPayload("00", "success", data, "invalid-sig");

        assertThatThrownBy(() -> paymentWebhookService.processPayOSWebhook(
                payload, "raw-body", "{}", "127.0.0.1"
        )).isInstanceOf(InvalidSignatureException.class);

        assertThat(webhookLogRepo.logs).hasSize(1);
        assertThat(webhookLogRepo.logs.get(0).isSignatureValid()).isFalse();
        assertThat(orderRepo.orders).isEmpty();
        assertThat(outboxRepo.events).isEmpty();
    }

    @Test
    @DisplayName("should process successful payment webhook and record transaction and outbox event")
    void should_process_successful_payment_webhook_and_record_transaction_and_outbox() {
        long orderCode = 123456L;
        PayOSWebhookData data = new PayOSWebhookData(
                orderCode, 100000L, "Thanh toan", "123", "REF-TXN-001",
                "2026-11-01 10:00:00", "VND", "link-1", "00", "success",
                null, null, null, null, null, null
        );
        PayOSWebhookPayload payload = new PayOSWebhookPayload("00", "success", data, "valid-sig");

        UUID orderId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Order order = new Order(
                orderId, orderCode, userId, ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(100000), "VND", "Test", OrderStatus.PENDING,
                "http://pay", "qr", Instant.now().plusSeconds(600)
        );
        orderRepo.save(order);

        paymentWebhookService.processPayOSWebhook(payload, "raw-body", "{}", "127.0.0.1");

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
    @DisplayName("should ignore duplicate webhook when order is already marked as PAID")
    void should_ignore_duplicate_webhook_when_order_is_already_paid() {
        long orderCode = 123456L;
        PayOSWebhookData data = new PayOSWebhookData(
                orderCode, 100000L, "Thanh toan", "123", "REF-TXN-001",
                "2026-11-01 10:00:00", "VND", "link-1", "00", "success",
                null, null, null, null, null, null
        );
        PayOSWebhookPayload payload = new PayOSWebhookPayload("00", "success", data, "valid-sig");

        Order order = new Order(
                UUID.randomUUID(), orderCode, UUID.randomUUID(), ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(100000), "VND", "Test", OrderStatus.PAID,
                "http://pay", "qr", Instant.now().plusSeconds(600)
        );
        orderRepo.save(order);

        paymentWebhookService.processPayOSWebhook(payload, "raw-body", "{}", "127.0.0.1");

        assertThat(transactionRepo.transactions).isEmpty();
        assertThat(outboxRepo.events).isEmpty();
    }

    @Test
    @DisplayName("should record failed payment when webhook code is not 00")
    void should_record_failed_payment_when_code_is_not_00() {
        long orderCode = 123456L;
        PayOSWebhookData data = new PayOSWebhookData(
                orderCode, 100000L, "Thanh toan", "123", "REF-TXN-002",
                "2026-11-01 10:00:00", "VND", "link-1", "01", "Payment cancelled by user",
                null, null, null, null, null, null
        );
        PayOSWebhookPayload payload = new PayOSWebhookPayload("01", "fail", data, "valid-sig");

        Order order = new Order(
                UUID.randomUUID(), orderCode, UUID.randomUUID(), ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(100000), "VND", "Test", OrderStatus.PENDING,
                "http://pay", "qr", Instant.now().plusSeconds(600)
        );
        orderRepo.save(order);

        paymentWebhookService.processPayOSWebhook(payload, "raw-body", "{}", "127.0.0.1");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.FAILED);
        assertThat(transactionRepo.transactions).hasSize(1);
        assertThat(transactionRepo.transactions.get(0).getStatus()).isEqualTo(TransactionStatus.FAILED);
        assertThat(outboxRepo.events).isEmpty();
    }

    @Test
    @DisplayName("should reject a signed webhook whose amount differs from the order")
    void should_reject_webhook_with_mismatched_amount() {
        long orderCode = 123456L;
        PayOSWebhookData data = new PayOSWebhookData(
                orderCode, 100000L, "Thanh toan", "123", "REF-TXN-003",
                "2026-11-01 10:00:00", "VND", "link-1", "00", "success",
                null, null, null, null, null, null
        );
        PayOSWebhookPayload payload = new PayOSWebhookPayload("00", "success", data, "valid-sig");
        Order order = new Order(
                UUID.randomUUID(), orderCode, UUID.randomUUID(), ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(200000), "VND", "Test", OrderStatus.PENDING,
                "http://pay", "qr", Instant.now().plusSeconds(600)
        );
        orderRepo.save(order);

        assertThatThrownBy(() -> paymentWebhookService.processPayOSWebhook(
                payload, "raw-body", "{}", "127.0.0.1"
        )).isInstanceOf(PaymentGatewayException.class)
                .hasMessageContaining("amount does not match");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(transactionRepo.transactions).isEmpty();
        assertThat(outboxRepo.events).isEmpty();
    }

    // --- Fakes ---
    private static class FakeOrderRepo implements OrderRepository {
        final Map<UUID, Order> orders = new HashMap<>();

        @Override public Order save(Order entity) { orders.put(entity.getId(), entity); return entity; }
        @Override public Optional<Order> findById(UUID id) { return Optional.ofNullable(orders.get(id)); }
        @Override public Optional<Order> findByOrderCode(Long code) {
            return orders.values().stream().filter(o -> o.getOrderCode().equals(code)).findFirst();
        }
        @Override public Optional<Order> findByOrderCodeWithLock(Long code) { return findByOrderCode(code); }
        @Override public Optional<Order> findByIdWithLock(UUID id) { return findById(id); }
        @Override public List<Order> findByUserIdOrderByCreatedAtDesc(UUID userId) { return List.of(); }
        @Override public List<Order> findExpiredOrders(OrderStatus status, Instant now) { return List.of(); }
        @Override public void flush() {}
        @Override public <S extends Order> S saveAndFlush(S entity) { return (S) save(entity); }
        @Override public <S extends Order> List<S> saveAllAndFlush(Iterable<S> entities) { return List.of(); }
        @Override public void deleteAllInBatch(Iterable<Order> entities) {}
        @Override public void deleteAllByIdInBatch(Iterable<UUID> uuids) {}
        @Override public void deleteAllInBatch() {}
        @Override public Order getOne(UUID uuid) { return orders.get(uuid); }
        @Override public Order getById(UUID uuid) { return orders.get(uuid); }
        @Override public Order getReferenceById(UUID uuid) { return orders.get(uuid); }
        @Override public <S extends Order> Optional<S> findOne(Example<S> example) { return Optional.empty(); }
        @Override public <S extends Order> List<S> findAll(Example<S> example) { return List.of(); }
        @Override public <S extends Order> List<S> findAll(Example<S> example, Sort sort) { return List.of(); }
        @Override public <S extends Order> Page<S> findAll(Example<S> example, Pageable pageable) { return Page.empty(); }
        @Override public <S extends Order> long count(Example<S> example) { return 0; }
        @Override public <S extends Order> boolean exists(Example<S> example) { return false; }
        @Override public <S extends Order, R> R findBy(Example<S> example, Function<FluentQuery.FetchableFluentQuery<S>, R> queryFunction) { return null; }
        @Override public <S extends Order> List<S> saveAll(Iterable<S> entities) { return List.of(); }
        @Override public boolean existsById(UUID uuid) { return orders.containsKey(uuid); }
        @Override public List<Order> findAll() { return new ArrayList<>(orders.values()); }
        @Override public List<Order> findAllById(Iterable<UUID> uuids) { return List.of(); }
        @Override public long count() { return orders.size(); }
        @Override public void deleteById(UUID uuid) { orders.remove(uuid); }
        @Override public void delete(Order entity) { orders.remove(entity.getId()); }
        @Override public void deleteAllById(Iterable<? extends UUID> uuids) {}
        @Override public void deleteAll(Iterable<? extends Order> entities) {}
        @Override public void deleteAll() { orders.clear(); }
        @Override public List<Order> findAll(Sort sort) { return findAll(); }
        @Override public Page<Order> findAll(Pageable pageable) { return Page.empty(); }
    }

    private static class FakeTransactionRepo implements TransactionRepository {
        final List<Transaction> transactions = new ArrayList<>();

        @Override public Transaction save(Transaction entity) { transactions.add(entity); return entity; }
        @Override public Optional<Transaction> findByProviderAndProviderTxnId(String provider, String txnId) {
            return transactions.stream().filter(t -> t.getProvider().equals(provider) && txnId.equals(t.getProviderTxnId())).findFirst();
        }
        @Override public List<Transaction> findByOrderIdOrderByCreatedAtDesc(UUID orderId) {
            return transactions.stream().filter(t -> t.getOrder().getId().equals(orderId)).toList();
        }
        @Override public void flush() {}
        @Override public <S extends Transaction> S saveAndFlush(S entity) { return (S) save(entity); }
        @Override public <S extends Transaction> List<S> saveAllAndFlush(Iterable<S> entities) { return List.of(); }
        @Override public void deleteAllInBatch(Iterable<Transaction> entities) {}
        @Override public void deleteAllByIdInBatch(Iterable<UUID> uuids) {}
        @Override public void deleteAllInBatch() {}
        @Override public Transaction getOne(UUID uuid) { return null; }
        @Override public Transaction getById(UUID uuid) { return null; }
        @Override public Transaction getReferenceById(UUID uuid) { return null; }
        @Override public <S extends Transaction> Optional<S> findOne(Example<S> example) { return Optional.empty(); }
        @Override public <S extends Transaction> List<S> findAll(Example<S> example) { return List.of(); }
        @Override public <S extends Transaction> List<S> findAll(Example<S> example, Sort sort) { return List.of(); }
        @Override public <S extends Transaction> Page<S> findAll(Example<S> example, Pageable pageable) { return Page.empty(); }
        @Override public <S extends Transaction> long count(Example<S> example) { return 0; }
        @Override public <S extends Transaction> boolean exists(Example<S> example) { return false; }
        @Override public <S extends Transaction, R> R findBy(Example<S> example, Function<FluentQuery.FetchableFluentQuery<S>, R> queryFunction) { return null; }
        @Override public <S extends Transaction> List<S> saveAll(Iterable<S> entities) { return List.of(); }
        @Override public Optional<Transaction> findById(UUID uuid) { return Optional.empty(); }
        @Override public boolean existsById(UUID uuid) { return false; }
        @Override public List<Transaction> findAll() { return transactions; }
        @Override public List<Transaction> findAllById(Iterable<UUID> uuids) { return List.of(); }
        @Override public long count() { return transactions.size(); }
        @Override public void deleteById(UUID uuid) {}
        @Override public void delete(Transaction entity) {}
        @Override public void deleteAllById(Iterable<? extends UUID> uuids) {}
        @Override public void deleteAll(Iterable<? extends Transaction> entities) {}
        @Override public void deleteAll() { transactions.clear(); }
        @Override public List<Transaction> findAll(Sort sort) { return transactions; }
        @Override public Page<Transaction> findAll(Pageable pageable) { return Page.empty(); }
    }

    private static class FakeOutboxRepo implements OutboxRepository {
        final List<OutboxEvent> events = new ArrayList<>();

        @Override public OutboxEvent save(OutboxEvent entity) { events.add(entity); return entity; }
        @Override public List<OutboxEvent> findUnpublishedEvents() { return events.stream().filter(e -> e.getPublishedAt() == null).toList(); }
        @Override public void flush() {}
        @Override public <S extends OutboxEvent> S saveAndFlush(S entity) { return (S) save(entity); }
        @Override public <S extends OutboxEvent> List<S> saveAllAndFlush(Iterable<S> entities) { return List.of(); }
        @Override public void deleteAllInBatch(Iterable<OutboxEvent> entities) {}
        @Override public void deleteAllByIdInBatch(Iterable<Long> longs) {}
        @Override public void deleteAllInBatch() {}
        @Override public OutboxEvent getOne(Long aLong) { return null; }
        @Override public OutboxEvent getById(Long aLong) { return null; }
        @Override public OutboxEvent getReferenceById(Long aLong) { return null; }
        @Override public <S extends OutboxEvent> Optional<S> findOne(Example<S> example) { return Optional.empty(); }
        @Override public <S extends OutboxEvent> List<S> findAll(Example<S> example) { return List.of(); }
        @Override public <S extends OutboxEvent> List<S> findAll(Example<S> example, Sort sort) { return List.of(); }
        @Override public <S extends OutboxEvent> Page<S> findAll(Example<S> example, Pageable pageable) { return Page.empty(); }
        @Override public <S extends OutboxEvent> long count(Example<S> example) { return 0; }
        @Override public <S extends OutboxEvent> boolean exists(Example<S> example) { return false; }
        @Override public <S extends OutboxEvent, R> R findBy(Example<S> example, Function<FluentQuery.FetchableFluentQuery<S>, R> queryFunction) { return null; }
        @Override public <S extends OutboxEvent> List<S> saveAll(Iterable<S> entities) { return List.of(); }
        @Override public Optional<OutboxEvent> findById(Long aLong) { return events.stream().filter(e -> aLong.equals(e.getId())).findFirst(); }
        @Override public boolean existsById(Long aLong) { return false; }
        @Override public List<OutboxEvent> findAll() { return events; }
        @Override public List<OutboxEvent> findAllById(Iterable<Long> longs) { return List.of(); }
        @Override public long count() { return events.size(); }
        @Override public void deleteById(Long aLong) {}
        @Override public void delete(OutboxEvent entity) {}
        @Override public void deleteAllById(Iterable<? extends Long> longs) {}
        @Override public void deleteAll(Iterable<? extends OutboxEvent> entities) {}
        @Override public void deleteAll() { events.clear(); }
        @Override public List<OutboxEvent> findAll(Sort sort) { return events; }
        @Override public Page<OutboxEvent> findAll(Pageable pageable) { return Page.empty(); }
    }

    private static class FakeWebhookLogRepo implements WebhookLogRepository {
        final List<WebhookLog> logs = new ArrayList<>();
        @Override public WebhookLog save(WebhookLog entity) { logs.add(entity); return entity; }
        @Override public void flush() {}
        @Override public <S extends WebhookLog> S saveAndFlush(S entity) { return (S) save(entity); }
        @Override public <S extends WebhookLog> List<S> saveAllAndFlush(Iterable<S> entities) { return List.of(); }
        @Override public void deleteAllInBatch(Iterable<WebhookLog> entities) {}
        @Override public void deleteAllByIdInBatch(Iterable<Long> longs) {}
        @Override public void deleteAllInBatch() {}
        @Override public WebhookLog getOne(Long aLong) { return null; }
        @Override public WebhookLog getById(Long aLong) { return null; }
        @Override public WebhookLog getReferenceById(Long aLong) { return null; }
        @Override public <S extends WebhookLog> Optional<S> findOne(Example<S> example) { return Optional.empty(); }
        @Override public <S extends WebhookLog> List<S> findAll(Example<S> example) { return List.of(); }
        @Override public <S extends WebhookLog> List<S> findAll(Example<S> example, Sort sort) { return List.of(); }
        @Override public <S extends WebhookLog> Page<S> findAll(Example<S> example, Pageable pageable) { return Page.empty(); }
        @Override public <S extends WebhookLog> long count(Example<S> example) { return 0; }
        @Override public <S extends WebhookLog> boolean exists(Example<S> example) { return false; }
        @Override public <S extends WebhookLog, R> R findBy(Example<S> example, Function<FluentQuery.FetchableFluentQuery<S>, R> queryFunction) { return null; }
        @Override public <S extends WebhookLog> List<S> saveAll(Iterable<S> entities) { return List.of(); }
        @Override public Optional<WebhookLog> findById(Long aLong) { return Optional.empty(); }
        @Override public boolean existsById(Long aLong) { return false; }
        @Override public List<WebhookLog> findAll() { return logs; }
        @Override public List<WebhookLog> findAllById(Iterable<Long> longs) { return List.of(); }
        @Override public long count() { return logs.size(); }
        @Override public void deleteById(Long aLong) {}
        @Override public void delete(WebhookLog entity) {}
        @Override public void deleteAllById(Iterable<? extends Long> longs) {}
        @Override public void deleteAll(Iterable<? extends WebhookLog> entities) {}
        @Override public void deleteAll() { logs.clear(); }
        @Override public List<WebhookLog> findAll(Sort sort) { return logs; }
        @Override public Page<WebhookLog> findAll(Pageable pageable) { return Page.empty(); }
    }

    private static class FakeGateway implements PaymentGatewayPort {
        boolean signatureValid = true;

        @Override public PaymentLinkResult createPaymentLink(PaymentLinkCommand command) { return null; }
        @Override
        public PaymentWebhookNotification parseAndVerifyWebhook(String rawPayload) {
            if (!signatureValid) {
                throw new InvalidSignatureException("Invalid signature");
            }
            try {
                var root = new ObjectMapper().readTree(rawPayload);
                var data = root.path("data");
                return new PaymentWebhookNotification(
                        data.path("orderCode").asLong(),
                        BigDecimal.valueOf(data.path("amount").asLong()),
                        data.path("reference").asText(),
                        data.path("paymentLinkId").asText(),
                        "00".equals(root.path("code").asText())
                );
            } catch (Exception e) {
                throw new IllegalArgumentException(e);
            }
        }
        @Override public PaymentLinkResult getPaymentLinkInfo(Long orderCode) { return null; }
        @Override public boolean cancelPaymentLink(Long orderCode, String cancellationReason) { return true; }
        @Override public String getProviderName() { return "PAYOS"; }
    }
}
