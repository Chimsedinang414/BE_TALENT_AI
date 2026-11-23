package com.searchjob.payment.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.dto.request.CreateOrderRequest;
import com.searchjob.payment.dto.response.OrderResponse;
import com.searchjob.payment.dto.response.OrderStatusResponse;
import com.searchjob.payment.entity.IdempotencyKey;
import com.searchjob.payment.entity.ItemType;
import com.searchjob.payment.entity.Order;
import com.searchjob.payment.entity.OrderStatus;
import com.searchjob.payment.exception.InvalidOrderStateException;
import com.searchjob.payment.exception.OrderNotFoundException;
import com.searchjob.payment.exception.PaymentException;
import com.searchjob.payment.gateway.PaymentGatewayPort;
import com.searchjob.payment.gateway.PaymentGatewayRegistry;
import com.searchjob.payment.gateway.PaymentLinkCommand;
import com.searchjob.payment.gateway.PaymentLinkResult;
import com.searchjob.payment.gateway.PaymentWebhookNotification;
import com.searchjob.payment.repository.IdempotencyKeyRepository;
import com.searchjob.payment.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Example;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.repository.query.FluentQuery;
import org.springframework.security.access.AccessDeniedException;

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

class OrderServiceTest {

    private FakeOrderRepository orderRepository;
    private FakePaymentGateway paymentGateway;
    private FakeIdempotencyKeyRepository idempotencyKeyRepository;
    private PricingService pricingService;
    private OrderService orderService;

    @BeforeEach
    void setUp() {
        orderRepository = new FakeOrderRepository();
        paymentGateway = new FakePaymentGateway();
        idempotencyKeyRepository = new FakeIdempotencyKeyRepository();
        pricingService = new PricingService();
        orderService = new OrderService(
                orderRepository,
                new PaymentGatewayRegistry(List.of(paymentGateway)),
                pricingService,
                idempotencyKeyRepository,
                new ObjectMapper().findAndRegisterModules(),
                15
        );
    }

    @Test
    @DisplayName("should create order successfully when given valid request")
    void should_create_order_successfully_when_valid_request() {
        UUID userId = UUID.randomUUID();
        CreateOrderRequest request = new CreateOrderRequest(
                ItemType.SUBSCRIPTION,
                "plan-basic",
                BigDecimal.valueOf(499000),
                "Gói dịch vụ Basic",
                "VIETQR",
                "http://localhost:3000/success",
                "http://localhost:3000/cancel"
        );

        OrderResponse response = orderService.createOrder(userId, request);

        assertThat(response).isNotNull();
        assertThat(response.amount()).isEqualByComparingTo(BigDecimal.valueOf(499000));
        assertThat(response.status()).isEqualTo(OrderStatus.PENDING);
        assertThat(response.paymentProvider()).isEqualTo("VIETQR");
        assertThat(response.paymentUrl()).contains("https://example.test/vietqr/");
        assertThat(orderRepository.orders).hasSize(1);

        Order saved = orderRepository.orders.get(response.orderId());
        assertThat(saved.getUserId()).isEqualTo(userId);
        assertThat(saved.getItemType()).isEqualTo(ItemType.SUBSCRIPTION);
    }

    @Test
    @DisplayName("should route an order to the selected provider and persist it")
    void should_route_order_to_selected_provider() {
        FakePaymentGateway vietqr = new FakePaymentGateway("VIETQR");
        FakePaymentGateway momo = new FakePaymentGateway("MOMO");
        orderService = new OrderService(orderRepository,
                new PaymentGatewayRegistry(List.of(vietqr, momo)), pricingService, 15);
        CreateOrderRequest request = new CreateOrderRequest(
                ItemType.SUBSCRIPTION,
                "plan-basic",
                BigDecimal.valueOf(499000),
                "Subscription",
                "MOMO",
                "https://example.test/success",
                "https://example.test/cancel"
        );

        OrderResponse response = orderService.createOrder(UUID.randomUUID(), request);
        Order saved = orderRepository.orders.get(response.orderId());

        assertThat(response.paymentProvider()).isEqualTo("MOMO");
        assertThat(saved.getPaymentProvider()).isEqualTo("MOMO");
        assertThat(saved.getProviderOrderId()).isEqualTo("MOMO-" + saved.getOrderCode());
    }

    @Test
    @DisplayName("should throw PRICE_MISMATCH when client attempts price tampering")
    void should_throw_when_price_tampering_detected() {
        UUID userId = UUID.randomUUID();
        CreateOrderRequest tamperedRequest = new CreateOrderRequest(
                ItemType.SUBSCRIPTION,
                "plan-basic",
                BigDecimal.valueOf(1000), // Tampered price instead of 499000
                "Gói Basic giá rẻ bất thường",
                "VIETQR",
                "http://localhost:3000/success",
                "http://localhost:3000/cancel"
        );

        assertThatThrownBy(() -> orderService.createOrder(userId, tamperedRequest))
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
        Order order = new Order(
                orderId, 123456L, userId, ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(499000), "VND", "Test", OrderStatus.PENDING,
                "http://pay", "qr", Instant.now().plusSeconds(600)
        );
        orderRepository.save(order);

        OrderResponse response = orderService.getOrderById(orderId, userId, false);

        assertThat(response).isNotNull();
        assertThat(response.orderId()).isEqualTo(orderId);
    }

    @Test
    @DisplayName("should throw AccessDeniedException when non-owner non-admin requests order")
    void should_throw_access_denied_when_non_owner_requests() {
        UUID orderId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID callerId = UUID.randomUUID();
        Order order = new Order(
                orderId, 123456L, ownerId, ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(499000), "VND", "Test", OrderStatus.PENDING,
                "http://pay", "qr", Instant.now().plusSeconds(600)
        );
        orderRepository.save(order);

        assertThatThrownBy(() -> orderService.getOrderById(orderId, callerId, false))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("You do not have permission");
    }

    @Test
    @DisplayName("should throw OrderNotFoundException when order does not exist")
    void should_throw_order_not_found_when_order_does_not_exist() {
        UUID orderId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        assertThatThrownBy(() -> orderService.getOrderById(orderId, userId, false))
                .isInstanceOf(OrderNotFoundException.class)
                .hasMessageContaining("not found");
    }

    @Test
    @DisplayName("should return cached order when same idempotency key is reused")
    void should_return_cached_order_when_same_idempotency_key_reused() {
        UUID userId = UUID.randomUUID();
        String idempotencyKey = UUID.randomUUID().toString();
        CreateOrderRequest request = new CreateOrderRequest(
                ItemType.SUBSCRIPTION,
                "plan-basic",
                BigDecimal.valueOf(499000),
                "Gói dịch vụ Basic",
                "VIETQR",
                "http://localhost:3000/success",
                "http://localhost:3000/cancel"
        );

        OrderResponse firstResponse = orderService.createOrder(userId, request, idempotencyKey);
        OrderResponse secondResponse = orderService.createOrder(userId, request, idempotencyKey);

        assertThat(firstResponse).isNotNull();
        assertThat(secondResponse).isNotNull();
        assertThat(secondResponse.orderId()).isEqualTo(firstResponse.orderId());
        assertThat(secondResponse.orderCode()).isEqualTo(firstResponse.orderCode());
        assertThat(orderRepository.orders).hasSize(1);
    }

    @Test
    @DisplayName("should throw InvalidOrderStateException when idempotency key is reused with different request payload")
    void should_throw_when_idempotency_key_reused_with_different_payload() {
        UUID userId = UUID.randomUUID();
        String idempotencyKey = UUID.randomUUID().toString();
        CreateOrderRequest request1 = new CreateOrderRequest(
                ItemType.SUBSCRIPTION,
                "plan-basic",
                BigDecimal.valueOf(499000),
                "Gói dịch vụ Basic",
                "VIETQR",
                "http://localhost:3000/success",
                "http://localhost:3000/cancel"
        );
        CreateOrderRequest request2 = new CreateOrderRequest(
                ItemType.SUBSCRIPTION,
                "plan-pro",
                BigDecimal.valueOf(1499000),
                "Gói khác",
                "VIETQR",
                "http://localhost:3000/success",
                "http://localhost:3000/cancel"
        );

        orderService.createOrder(userId, request1, idempotencyKey);

        assertThatThrownBy(() -> orderService.createOrder(userId, request2, idempotencyKey))
                .isInstanceOf(InvalidOrderStateException.class)
                .hasMessageContaining("Idempotency key collision");
    }

    @Test
    @DisplayName("getOrderStatus should return lightweight status for owner")
    void should_return_order_status_for_owner() {
        UUID orderId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Order order = new Order(
                orderId, 987654L, userId, ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(499000), "VND", "Test", OrderStatus.PENDING,
                "http://pay.url", "http://qr.url", Instant.now().plusSeconds(600)
        );
        orderRepository.save(order);

        OrderStatusResponse response = orderService.getOrderStatus(orderId, userId, false);

        assertThat(response).isNotNull();
        assertThat(response.orderId()).isEqualTo(orderId);
        assertThat(response.orderCode()).isEqualTo(987654L);
        assertThat(response.status()).isEqualTo(OrderStatus.PENDING);
        assertThat(response.paymentUrl()).isEqualTo("http://pay.url");
    }

    @Test
    @DisplayName("getOrderStatus should allow admin to view status of any order")
    void should_allow_admin_to_get_order_status() {
        UUID orderId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        Order order = new Order(
                orderId, 987654L, ownerId, ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(499000), "VND", "Test", OrderStatus.PENDING,
                "http://pay.url", "http://qr.url", Instant.now().plusSeconds(600)
        );
        orderRepository.save(order);

        OrderStatusResponse response = orderService.getOrderStatus(orderId, adminId, true);

        assertThat(response).isNotNull();
        assertThat(response.orderId()).isEqualTo(orderId);
    }

    @Test
    @DisplayName("getOrderStatus should throw AccessDeniedException for non-owner non-admin")
    void should_throw_when_non_owner_requests_status() {
        UUID orderId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID strangerId = UUID.randomUUID();
        Order order = new Order(
                orderId, 987654L, ownerId, ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(499000), "VND", "Test", OrderStatus.PENDING,
                "http://pay.url", "http://qr.url", Instant.now().plusSeconds(600)
        );
        orderRepository.save(order);

        assertThatThrownBy(() -> orderService.getOrderStatus(orderId, strangerId, false))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("cancelOrder should successfully cancel a PENDING order and update status to CANCELLED")
    void should_cancel_pending_order_successfully() {
        UUID orderId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Order order = new Order(
                orderId, 987654L, userId, ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(499000), "VND", "Test", OrderStatus.PENDING,
                "http://pay.url", "http://qr.url", Instant.now().plusSeconds(600)
        );
        order.setPaymentProvider("VIETQR");
        orderRepository.save(order);

        OrderResponse response = orderService.cancelOrder(orderId, userId, false, "Changed mind");

        assertThat(response).isNotNull();
        assertThat(response.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(paymentGateway.lastCancelledOrderCode).isEqualTo(987654L);
        assertThat(orderRepository.orders.get(orderId).getStatus()).isEqualTo(OrderStatus.CANCELLED);
    }

    @Test
    @DisplayName("cancelOrder should throw InvalidOrderStateException when order is already PAID")
    void should_throw_when_cancelling_already_paid_order() {
        UUID orderId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Order order = new Order(
                orderId, 987654L, userId, ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(499000), "VND", "Test", OrderStatus.PAID,
                "http://pay.url", "http://qr.url", Instant.now().plusSeconds(600)
        );
        order.setPaymentProvider("VIETQR");
        orderRepository.save(order);

        assertThatThrownBy(() -> orderService.cancelOrder(orderId, userId, false, "Cancel"))
                .isInstanceOf(InvalidOrderStateException.class)
                .hasMessageContaining("Chỉ có thể hủy đơn hàng ở trạng thái PENDING");
    }

    @Test
    @DisplayName("cancelOrder should throw AccessDeniedException when non-owner non-admin tries to cancel")
    void should_throw_when_non_owner_tries_to_cancel() {
        UUID orderId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID strangerId = UUID.randomUUID();
        Order order = new Order(
                orderId, 987654L, ownerId, ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(499000), "VND", "Test", OrderStatus.PENDING,
                "http://pay.url", "http://qr.url", Instant.now().plusSeconds(600)
        );
        order.setPaymentProvider("VIETQR");
        orderRepository.save(order);

        assertThatThrownBy(() -> orderService.cancelOrder(orderId, strangerId, false, "Cancel"))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("getMyOrders should return paginated list filtered by status")
    void should_get_my_orders_with_status_filter() {
        UUID userId = UUID.randomUUID();
        Order pendingOrder = new Order(
                UUID.randomUUID(), 1001L, userId, ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(499000), "VND", "Pending", OrderStatus.PENDING,
                "http://pay", "qr", Instant.now().plusSeconds(600)
        );
        Order paidOrder = new Order(
                UUID.randomUUID(), 1002L, userId, ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(499000), "VND", "Paid", OrderStatus.PAID,
                "http://pay", "qr", Instant.now().plusSeconds(600)
        );
        orderRepository.save(pendingOrder);
        orderRepository.save(paidOrder);

        Page<OrderResponse> page = orderService.getMyOrders(userId, OrderStatus.PENDING, PageRequest.of(0, 10));

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent().get(0).status()).isEqualTo(OrderStatus.PENDING);
    }

    @Test
    @DisplayName("getMyOrders should return all user orders when status is not specified")
    void should_get_my_orders_without_status_filter() {
        UUID userId = UUID.randomUUID();
        Order pendingOrder = new Order(
                UUID.randomUUID(), 1001L, userId, ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(499000), "VND", "Pending", OrderStatus.PENDING,
                "http://pay", "qr", Instant.now().plusSeconds(600)
        );
        Order paidOrder = new Order(
                UUID.randomUUID(), 1002L, userId, ItemType.SUBSCRIPTION, "plan-basic",
                BigDecimal.valueOf(499000), "VND", "Paid", OrderStatus.PAID,
                "http://pay", "qr", Instant.now().plusSeconds(600)
        );
        orderRepository.save(pendingOrder);
        orderRepository.save(paidOrder);

        Page<OrderResponse> page = orderService.getMyOrders(userId, null, PageRequest.of(0, 10));

        assertThat(page.getTotalElements()).isEqualTo(2);
    }

    // --- Fake implementations for fast and deterministic testing ---
    private static class FakeOrderRepository implements OrderRepository {
        final Map<UUID, Order> orders = new HashMap<>();

        @Override
        public Order save(Order entity) {
            if (entity.getId() == null) {
                entity.setId(UUID.randomUUID());
            }
            orders.put(entity.getId(), entity);
            return entity;
        }

        @Override
        public Optional<Order> findById(UUID uuid) {
            return Optional.ofNullable(orders.get(uuid));
        }

        @Override
        public Optional<Order> findByOrderCode(Long orderCode) {
            return orders.values().stream().filter(o -> o.getOrderCode().equals(orderCode)).findFirst();
        }

        @Override
        public Optional<Order> findByOrderCodeWithLock(Long orderCode) {
            return findByOrderCode(orderCode);
        }

        @Override
        public Optional<Order> findByIdWithLock(UUID id) {
            return findById(id);
        }

        @Override
        public List<Order> findByUserIdOrderByCreatedAtDesc(UUID userId) {
            return orders.values().stream().filter(o -> o.getUserId().equals(userId)).toList();
        }

        @Override
        public Page<Order> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable) {
            List<Order> list = orders.values().stream()
                    .filter(o -> o.getUserId().equals(userId))
                    .toList();
            return new PageImpl<>(list, pageable, list.size());
        }

        @Override
        public Page<Order> findByUserIdAndStatusOrderByCreatedAtDesc(UUID userId, OrderStatus status, Pageable pageable) {
            List<Order> list = orders.values().stream()
                    .filter(o -> o.getUserId().equals(userId) && o.getStatus() == status)
                    .toList();
            return new PageImpl<>(list, pageable, list.size());
        }

        @Override
        public long countOrdersByStatus(OrderStatus status) {
            return orders.values().stream().filter(o -> o.getStatus() == status).count();
        }

        @Override
        public BigDecimal sumAmountByStatus(OrderStatus status) {
            return orders.values().stream()
                    .filter(o -> o.getStatus() == status)
                    .map(Order::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        @Override
        public List<Object[]> sumRevenueByProvider() {
            return List.of();
        }

        @Override
        public Page<Order> findAdminOrdersQuery(OrderStatus status, UUID userId, String paymentProvider, Pageable pageable) {
            return Page.empty(pageable);
        }

        @Override
        public List<Order> findExpiredOrders(OrderStatus status, Instant now) {
            return orders.values().stream()
                    .filter(o -> o.getStatus() == status && o.getExpiresAt().isBefore(now))
                    .toList();
        }

        // Default empty JPA methods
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

    private static class FakePaymentGateway implements PaymentGatewayPort {
        private final String providerName;
        Long lastCancelledOrderCode = null;

        FakePaymentGateway() {
            this("VIETQR");
        }

        FakePaymentGateway(String providerName) {
            this.providerName = providerName;
        }

        @Override
        public PaymentLinkResult createPaymentLink(PaymentLinkCommand command) {
            return new PaymentLinkResult(
                    command.orderCode(),
                    "https://example.test/" + providerName.toLowerCase() + "/" + command.orderCode(),
                    "mock-qr",
                    providerName + "-" + command.orderCode(),
                    "PENDING"
            );
        }

        @Override
        public PaymentWebhookNotification parseAndVerifyWebhook(String rawPayload) {
            throw new UnsupportedOperationException();
        }

        @Override
        public PaymentLinkResult getPaymentLinkInfo(Long orderCode) {
            return new PaymentLinkResult(orderCode, "url", "qr", "link", "PENDING");
        }

        @Override
        public boolean cancelPaymentLink(Long orderCode, String cancellationReason) {
            this.lastCancelledOrderCode = orderCode;
            return true;
        }

        @Override
        public String getProviderName() {
            return providerName;
        }
    }

    private static class FakeIdempotencyKeyRepository implements IdempotencyKeyRepository {
        final Map<String, IdempotencyKey> store = new HashMap<>();

        @Override
        public Optional<IdempotencyKey> findByKeyAndExpiresAtAfter(String key, Instant now) {
            IdempotencyKey record = store.get(key);
            if (record != null && record.getExpiresAt().isAfter(now)) {
                return Optional.of(record);
            }
            return Optional.empty();
        }

        @Override
        public void deleteByExpiresAtBefore(Instant now) {
            store.entrySet().removeIf(e -> e.getValue().getExpiresAt().isBefore(now));
        }

        @Override
        public <S extends IdempotencyKey> S save(S entity) {
            store.put(entity.getKey(), entity);
            return entity;
        }

        @Override public void flush() {}
        @Override public <S extends IdempotencyKey> S saveAndFlush(S entity) { return save(entity); }
        @Override public <S extends IdempotencyKey> List<S> saveAllAndFlush(Iterable<S> entities) { return List.of(); }
        @Override public void deleteAllInBatch(Iterable<IdempotencyKey> entities) {}
        @Override public void deleteAllByIdInBatch(Iterable<String> strings) {}
        @Override public void deleteAllInBatch() {}
        @Override public IdempotencyKey getOne(String s) { return store.get(s); }
        @Override public IdempotencyKey getById(String s) { return store.get(s); }
        @Override public IdempotencyKey getReferenceById(String s) { return store.get(s); }
        @Override public <S extends IdempotencyKey> Optional<S> findOne(Example<S> example) { return Optional.empty(); }
        @Override public <S extends IdempotencyKey> List<S> findAll(Example<S> example) { return List.of(); }
        @Override public <S extends IdempotencyKey> List<S> findAll(Example<S> example, Sort sort) { return List.of(); }
        @Override public <S extends IdempotencyKey> Page<S> findAll(Example<S> example, Pageable pageable) { return Page.empty(); }
        @Override public <S extends IdempotencyKey> long count(Example<S> example) { return 0; }
        @Override public <S extends IdempotencyKey> boolean exists(Example<S> example) { return false; }
        @Override public <S extends IdempotencyKey, R> R findBy(Example<S> example, Function<FluentQuery.FetchableFluentQuery<S>, R> queryFunction) { return null; }
        @Override public <S extends IdempotencyKey> List<S> saveAll(Iterable<S> entities) { return List.of(); }
        @Override public Optional<IdempotencyKey> findById(String s) { return Optional.ofNullable(store.get(s)); }
        @Override public boolean existsById(String s) { return store.containsKey(s); }
        @Override public List<IdempotencyKey> findAll() { return new ArrayList<>(store.values()); }
        @Override public List<IdempotencyKey> findAllById(Iterable<String> strings) { return List.of(); }
        @Override public long count() { return store.size(); }
        @Override public void deleteById(String s) { store.remove(s); }
        @Override public void delete(IdempotencyKey entity) { store.remove(entity.getKey()); }
        @Override public void deleteAllById(Iterable<? extends String> strings) {}
        @Override public void deleteAll(Iterable<? extends IdempotencyKey> entities) {}
        @Override public void deleteAll() { store.clear(); }
        @Override public List<IdempotencyKey> findAll(Sort sort) { return findAll(); }
        @Override public Page<IdempotencyKey> findAll(Pageable pageable) { return Page.empty(); }
    }
}
