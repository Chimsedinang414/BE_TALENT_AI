package com.searchjob.payment.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.adapter.out.gateway.PaymentGatewayRegistry;
import com.searchjob.payment.adapter.out.messaging.JacksonEventPayloadSerializerAdapter;
import com.searchjob.payment.application.port.in.CreateOrderCommand;
import com.searchjob.payment.application.port.out.IdempotencyPersistencePort;
import com.searchjob.payment.application.port.out.OrderPersistencePort;
import com.searchjob.payment.application.port.out.PaymentGatewayPort;
import com.searchjob.payment.application.port.out.TransactionPort;
import com.searchjob.payment.domain.exception.ConcurrentRequestException;
import com.searchjob.payment.domain.exception.InvalidOrderStateException;
import com.searchjob.payment.domain.exception.OrderNotFoundException;
import com.searchjob.payment.domain.exception.PaymentException;
import com.searchjob.payment.domain.exception.PaymentGatewayException;
import com.searchjob.payment.domain.exception.UnauthorizedOrderAccessException;
import com.searchjob.payment.domain.model.IdempotencyRecord;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderApplicationServiceTest {

    private InMemoryOrderPort orderRepository;
    private FakePaymentGateway paymentGateway;
    private InMemoryIdempotencyPort idempotencyRepository;
    private PricingApplicationService pricingService;
    private OrderApplicationService orderService;

    @BeforeEach
    void setUp() {
        orderRepository = new InMemoryOrderPort();
        paymentGateway = new FakePaymentGateway();
        idempotencyRepository = new InMemoryIdempotencyPort();
        pricingService = new PricingApplicationService();
        orderService = new OrderApplicationService(
                orderRepository,
                new PaymentGatewayRegistry(List.of(paymentGateway)),
                pricingService,
                idempotencyRepository,
                null,
                new JacksonEventPayloadSerializerAdapter(new ObjectMapper().findAndRegisterModules()),
                TransactionPort.direct(),
                15
        );
    }

    @Test
    @DisplayName("should create order successfully when given valid request")
    void should_create_order_successfully_when_valid_request() {
        UUID userId = UUID.randomUUID();
        CreateOrderCommand command = new CreateOrderCommand(
                userId, ItemType.SUBSCRIPTION, "BASIC", BigDecimal.valueOf(499000),
                "Gói dịch vụ Basic", "VIETQR",
                "http://localhost:3000/success", "http://localhost:3000/cancel", null);

        Order order = orderService.createOrder(command);

        assertThat(order).isNotNull();
        assertThat(order.getAmount()).isEqualByComparingTo(BigDecimal.valueOf(499000));
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(order.getPaymentProvider()).isEqualTo("VIETQR");
        assertThat(order.getPaymentUrl()).contains("https://example.test/vietqr/");
        assertThat(orderRepository.orders).hasSize(1);
        assertThat(order.getUserId()).isEqualTo(userId);
        assertThat(order.getItemType()).isEqualTo(ItemType.SUBSCRIPTION);
    }

    @Test
    @DisplayName("should route an order to the selected provider and persist it")
    void should_route_order_to_selected_provider() {
        FakePaymentGateway vietqr = new FakePaymentGateway("VIETQR");
        FakePaymentGateway momo = new FakePaymentGateway("MOMO");
        orderService = new OrderApplicationService(
                orderRepository,
                new PaymentGatewayRegistry(List.of(vietqr, momo)),
                pricingService,
                null,
                null,
                null,
                TransactionPort.direct(),
                15
        );

        CreateOrderCommand command = new CreateOrderCommand(
                UUID.randomUUID(), ItemType.SUBSCRIPTION, "BASIC", BigDecimal.valueOf(499000),
                "Subscription", "MOMO", "https://example.test/success", "https://example.test/cancel", null);

        Order saved = orderService.createOrder(command);

        assertThat(saved.getPaymentProvider()).isEqualTo("MOMO");
        assertThat(saved.getProviderOrderId()).isEqualTo("MOMO-" + saved.getOrderCode());
    }

    @Test
    @DisplayName("should throw PRICE_MISMATCH when client attempts price tampering")
    void should_throw_when_price_tampering_detected() {
        CreateOrderCommand tampered = new CreateOrderCommand(
                UUID.randomUUID(), ItemType.SUBSCRIPTION, "BASIC", BigDecimal.valueOf(1000),
                "Gói Basic giá rẻ bất thường", "VIETQR",
                "http://localhost:3000/success", "http://localhost:3000/cancel", null);

        assertThatThrownBy(() -> orderService.createOrder(tampered))
                .isInstanceOf(PaymentException.class)
                .hasFieldOrPropertyWithValue("errorCode", "PRICE_MISMATCH")
                .hasMessageContaining("Price tampering detected");

        assertThat(orderRepository.orders).isEmpty();
    }

    @Test
    @DisplayName("should return order by id when current user is the owner")
    void should_return_order_by_id_when_owner_requests() {
        UUID orderId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        orderRepository.saveOrder(sampleOrder(orderId, 123456L, userId, OrderStatus.PENDING));

        Order found = orderService.getOrderById(orderId, userId, false);

        assertThat(found).isNotNull();
        assertThat(found.getId()).isEqualTo(orderId);
    }

    @Test
    @DisplayName("should throw UnauthorizedOrderAccessException when non-owner non-admin requests order")
    void should_throw_access_denied_when_non_owner_requests() {
        UUID orderId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID callerId = UUID.randomUUID();
        orderRepository.saveOrder(sampleOrder(orderId, 123456L, ownerId, OrderStatus.PENDING));

        assertThatThrownBy(() -> orderService.getOrderById(orderId, callerId, false))
                .isInstanceOf(UnauthorizedOrderAccessException.class)
                .hasMessageContaining("You do not have permission");
    }

    @Test
    @DisplayName("should throw OrderNotFoundException when order does not exist")
    void should_throw_order_not_found_when_order_does_not_exist() {
        assertThatThrownBy(() -> orderService.getOrderById(UUID.randomUUID(), UUID.randomUUID(), false))
                .isInstanceOf(OrderNotFoundException.class)
                .hasMessageContaining("not found");
    }

    @Test
    @DisplayName("should return cached order when same idempotency key is reused")
    void should_return_cached_order_when_same_idempotency_key_reused() {
        UUID userId = UUID.randomUUID();
        String idempotencyKey = UUID.randomUUID().toString();
        CreateOrderCommand command = new CreateOrderCommand(
                userId, ItemType.SUBSCRIPTION, "BASIC", BigDecimal.valueOf(499000),
                "Gói dịch vụ Basic", "VIETQR",
                "http://localhost:3000/success", "http://localhost:3000/cancel", idempotencyKey);

        Order first = orderService.createOrder(command);
        Order second = orderService.createOrder(command);

        assertThat(second).isNotNull();
        assertThat(second.getId()).isEqualTo(first.getId());
        assertThat(second.getOrderCode()).isEqualTo(first.getOrderCode());
        assertThat(orderRepository.orders).hasSize(1);
    }

    @Test
    @DisplayName("should throw InvalidOrderStateException when idempotency key is reused with different request payload")
    void should_throw_when_idempotency_key_reused_with_different_payload() {
        UUID userId = UUID.randomUUID();
        String idempotencyKey = UUID.randomUUID().toString();
        CreateOrderCommand first = new CreateOrderCommand(
                userId, ItemType.SUBSCRIPTION, "BASIC", BigDecimal.valueOf(499000),
                "Gói dịch vụ Basic", "VIETQR",
                "http://localhost:3000/success", "http://localhost:3000/cancel", idempotencyKey);
        CreateOrderCommand second = new CreateOrderCommand(
                userId, ItemType.SUBSCRIPTION, "PRO", BigDecimal.valueOf(1499000),
                "Gói khác", "VIETQR",
                "http://localhost:3000/success", "http://localhost:3000/cancel", idempotencyKey);

        orderService.createOrder(first);

        assertThatThrownBy(() -> orderService.createOrder(second))
                .isInstanceOf(InvalidOrderStateException.class)
                .hasMessageContaining("Idempotency key collision");
    }

    @Test
    @DisplayName("getOrderStatus should return lightweight status for owner and admin and deny stranger")
    void should_enforce_ownership_for_order_status() {
        UUID orderId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        UUID strangerId = UUID.randomUUID();
        orderRepository.saveOrder(sampleOrder(orderId, 987654L, ownerId, OrderStatus.PENDING));

        Order ownerView = orderService.getOrderStatus(orderId, ownerId, false);
        Order adminView = orderService.getOrderStatus(orderId, adminId, true);

        assertThat(ownerView.getOrderCode()).isEqualTo(987654L);
        assertThat(adminView.getId()).isEqualTo(orderId);
        assertThatThrownBy(() -> orderService.getOrderStatus(orderId, strangerId, false))
                .isInstanceOf(UnauthorizedOrderAccessException.class);
    }

    @Test
    @DisplayName("cancelOrder should successfully cancel a PENDING order and reject PAID or stranger")
    void should_handle_cancel_order_rules() {
        UUID orderId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID strangerId = UUID.randomUUID();
        Order order = sampleOrder(orderId, 987654L, userId, OrderStatus.PENDING);
        order.setPaymentProvider("VIETQR");
        orderRepository.saveOrder(order);

        assertThatThrownBy(() -> orderService.cancelOrder(orderId, strangerId, false, "Cancel"))
                .isInstanceOf(UnauthorizedOrderAccessException.class);

        Order cancelled = orderService.cancelOrder(orderId, userId, false, "Changed mind");
        assertThat(cancelled.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(paymentGateway.lastCancelledOrderCode).isEqualTo(987654L);

        Order paid = sampleOrder(UUID.randomUUID(), 987655L, userId, OrderStatus.PAID);
        paid.setPaymentProvider("VIETQR");
        orderRepository.saveOrder(paid);
        assertThatThrownBy(() -> orderService.cancelOrder(paid.getId(), userId, false, "Cancel"))
                .isInstanceOf(InvalidOrderStateException.class)
                .hasMessageContaining("Chỉ có thể hủy đơn hàng ở trạng thái PENDING");
    }

    @Test
    @DisplayName("getMyOrders should return paginated list filtered by optional status")
    void should_get_my_orders_with_optional_status_filter() {
        UUID userId = UUID.randomUUID();
        orderRepository.saveOrder(sampleOrder(UUID.randomUUID(), 1001L, userId, OrderStatus.PENDING));
        orderRepository.saveOrder(sampleOrder(UUID.randomUUID(), 1002L, userId, OrderStatus.PAID));

        PagedResult<Order> filtered = orderService.getMyOrders(userId, OrderStatus.PENDING, PageQuery.of(0, 10));
        PagedResult<Order> all = orderService.getMyOrders(userId, null, PageQuery.of(0, 10));

        assertThat(filtered.totalElements()).isEqualTo(1);
        assertThat(filtered.content().get(0).getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(all.totalElements()).isEqualTo(2);
    }

    @Test
    @DisplayName("should reject concurrent duplicate Idempotency-Key while initial request is still in progress")
    void should_throw_concurrent_request_when_key_in_progress() {
        UUID userId = UUID.randomUUID();
        String key = "concurrent-key-1";
        CreateOrderCommand command = new CreateOrderCommand(
                userId, ItemType.SUBSCRIPTION, "BASIC", BigDecimal.valueOf(499000),
                "Basic", "VIETQR", "http://ok", "http://cancel", key);

        // Simulate an active in-progress claim placed by a concurrent thread
        String raw = userId + "|" + ItemType.SUBSCRIPTION + "|BASIC|" + BigDecimal.valueOf(499000) + "|VIETQR";
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            String hash = java.util.HexFormat.of().formatHex(digest.digest(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            idempotencyRepository.saveIdempotencyKey(new IdempotencyRecord(
                    key, hash, 102, null, Instant.now().plusSeconds(300)));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        assertThatThrownBy(() -> orderService.createOrder(command))
                .isInstanceOf(ConcurrentRequestException.class);
    }

    @Test
    @DisplayName("should release idempotency key and mark local order FAILED when gateway fails so client can retry")
    void should_release_idempotency_key_when_gateway_fails_allowing_retry() {
        paymentGateway.failCreatePayment = true;
        UUID userId = UUID.randomUUID();
        String key = "retryable-key-1";
        CreateOrderCommand command = new CreateOrderCommand(
                userId, ItemType.SUBSCRIPTION, "BASIC", BigDecimal.valueOf(499000),
                "Basic", "VIETQR", "http://ok", "http://cancel", key);

        assertThatThrownBy(() -> orderService.createOrder(command))
                .isInstanceOf(PaymentGatewayException.class);

        assertThat(idempotencyRepository.store).isEmpty();
        assertThat(orderRepository.orders.values()).hasSize(1);
        assertThat(orderRepository.orders.values().iterator().next().getStatus()).isEqualTo(OrderStatus.FAILED);

        // Client retries with same Idempotency-Key after gateway recovers
        paymentGateway.failCreatePayment = false;
        Order retryOrder = orderService.createOrder(command);
        assertThat(retryOrder.getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(retryOrder.getProviderOrderId()).isNotBlank();
    }

    @Test
    @DisplayName("should purge expired idempotency keys")
    void should_purge_expired_idempotency_keys() {
        idempotencyRepository.saveIdempotencyKey(new IdempotencyRecord(
                "expired", "h1", 201, "{}", Instant.now().minusSeconds(60)));
        idempotencyRepository.saveIdempotencyKey(new IdempotencyRecord(
                "active", "h2", 201, "{}", Instant.now().plusSeconds(3600)));

        int deleted = orderService.purgeExpiredIdempotencyKeys();

        assertThat(deleted).isEqualTo(1);
        assertThat(idempotencyRepository.store).containsOnlyKeys("active");
    }

    private Order sampleOrder(UUID orderId, Long orderCode, UUID userId, OrderStatus status) {
        return new Order(
                orderId, orderCode, userId, ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(499000), "VND", "Test", status,
                "http://pay.url", "http://qr.url", Instant.now().plusSeconds(600)
        );
    }

    private static class InMemoryOrderPort implements OrderPersistencePort {
        final Map<UUID, Order> orders = new HashMap<>();

        @Override public Optional<Order> findByOrderCode(Long orderCode) {
            return orders.values().stream().filter(o -> o.getOrderCode().equals(orderCode)).findFirst();
        }
        @Override public Optional<Order> findByOrderCodeWithLock(Long orderCode) { return findByOrderCode(orderCode); }
        @Override public Optional<Order> findByIdWithLock(UUID id) { return findOrderById(id); }
        @Override public Optional<Order> findOrderById(UUID id) { return Optional.ofNullable(orders.get(id)); }
        @Override public Order saveOrder(Order order) {
            if (order.getId() == null) order.setId(UUID.randomUUID());
            orders.put(order.getId(), order);
            return order;
        }
        @Override public List<Order> findByUserIdOrderByCreatedAtDesc(UUID userId) {
            return orders.values().stream().filter(o -> o.getUserId().equals(userId)).toList();
        }
        @Override public PagedResult<Order> findByUserIdOrderByCreatedAtDesc(UUID userId, PageQuery pageQuery) {
            List<Order> list = findByUserIdOrderByCreatedAtDesc(userId);
            return new PagedResult<>(list, pageQuery.page(), pageQuery.size(), list.size(), 1);
        }
        @Override public PagedResult<Order> findByUserIdAndStatusOrderByCreatedAtDesc(UUID userId, OrderStatus status, PageQuery pageQuery) {
            List<Order> list = orders.values().stream()
                    .filter(o -> o.getUserId().equals(userId) && o.getStatus() == status)
                    .toList();
            return new PagedResult<>(list, pageQuery.page(), pageQuery.size(), list.size(), 1);
        }
        @Override public List<Order> findExpiredOrders(OrderStatus status, Instant now) { return List.of(); }
        @Override public PagedResult<Order> findAllOrders(OrderStatus status, UUID userId, String paymentProvider, PageQuery pageQuery) {
            return PagedResult.empty(pageQuery);
        }
        @Override public long countOrders() { return orders.size(); }
        @Override public long countOrdersByStatus(OrderStatus status) { return 0; }
        @Override public BigDecimal sumAmountByStatus(OrderStatus status) { return BigDecimal.ZERO; }
        @Override public Map<String, BigDecimal> sumRevenueByProvider() { return Map.of(); }
    }

    private static class InMemoryIdempotencyPort implements IdempotencyPersistencePort {
        final Map<String, IdempotencyRecord> store = new HashMap<>();

        @Override public Optional<IdempotencyRecord> findByKeyAndExpiresAtAfter(String key, Instant now) {
            IdempotencyRecord record = store.get(key);
            return (record != null && record.getExpiresAt().isAfter(now)) ? Optional.of(record) : Optional.empty();
        }
        @Override public IdempotencyRecord saveIdempotencyKey(IdempotencyRecord record) {
            store.put(record.getKey(), record);
            return record;
        }
        @Override public void deleteByExpiresAtBefore(Instant now) {
            store.entrySet().removeIf(e -> e.getValue().getExpiresAt().isBefore(now));
        }
        @Override public int purgeExpiredKeys(Instant now) {
            int before = store.size();
            deleteByExpiresAtBefore(now);
            return before - store.size();
        }
        @Override public void releaseKey(String key) {
            store.remove(key);
        }
    }

    private static class FakePaymentGateway implements PaymentGatewayPort {
        private final String providerName;
        Long lastCancelledOrderCode = null;
        boolean failCreatePayment = false;

        FakePaymentGateway() { this("VIETQR"); }
        FakePaymentGateway(String providerName) { this.providerName = providerName; }

        @Override public PaymentLinkResult createPaymentLink(PaymentLinkCommand command) {
            if (failCreatePayment) {
                throw new PaymentGatewayException("Simulated PSP timeout");
            }
            return new PaymentLinkResult(
                    command.orderCode(),
                    "https://example.test/" + providerName.toLowerCase() + "/" + command.orderCode(),
                    "mock-qr",
                    providerName + "-" + command.orderCode(),
                    "PENDING");
        }
        @Override public PaymentWebhookNotification parseAndVerifyWebhook(String rawPayload) { throw new UnsupportedOperationException(); }
        @Override public PaymentLinkResult getPaymentLinkInfo(Long orderCode) { return new PaymentLinkResult(orderCode, "url", "qr", "link", "PENDING"); }
        @Override public boolean cancelPaymentLink(Long orderCode, String cancellationReason) {
            this.lastCancelledOrderCode = orderCode;
            return true;
        }
        @Override public String getProviderName() { return providerName; }
    }
}
