package com.searchjob.payment.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.dto.request.CreateOrderRequest;
import com.searchjob.payment.dto.response.OrderResponse;
import com.searchjob.payment.dto.response.OrderStatusResponse;
import com.searchjob.payment.dto.response.PaymentStatisticsResponse;
import com.searchjob.payment.dto.response.TransactionResponse;
import com.searchjob.payment.application.port.in.OrderUseCases;
import com.searchjob.payment.entity.IdempotencyKey;
import com.searchjob.payment.entity.Order;
import com.searchjob.payment.entity.OrderStatus;
import com.searchjob.payment.exception.InvalidOrderStateException;
import com.searchjob.payment.exception.OrderNotFoundException;
import com.searchjob.payment.gateway.PaymentGatewayPort;
import com.searchjob.payment.gateway.PaymentGatewayRegistry;
import com.searchjob.payment.gateway.PaymentLinkCommand;
import com.searchjob.payment.gateway.PaymentLinkResult;
import com.searchjob.payment.application.port.out.IdempotencyPersistencePort;
import com.searchjob.payment.application.port.out.OrderPersistencePort;
import com.searchjob.payment.application.port.out.TransactionPersistencePort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class OrderService implements OrderUseCases {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private static final long EPOCH_2024_01_01 = 1704067200L;

    private final OrderPersistencePort orderRepository;
    private final PaymentGatewayRegistry gatewayRegistry;
    private final PricingService pricingService;
    private final IdempotencyPersistencePort idempotencyKeyRepository;
    private final ObjectMapper objectMapper;
    private final TransactionPersistencePort transactionRepository;
    private final int orderExpiryMinutes;
    private final SecureRandom secureRandom = new SecureRandom();

    @Autowired
    public OrderService(OrderPersistencePort orderRepository,
                        PaymentGatewayRegistry gatewayRegistry,
                        PricingService pricingService,
                        @Autowired(required = false) IdempotencyPersistencePort idempotencyKeyRepository,
                        @Autowired(required = false) ObjectMapper objectMapper,
                        @Autowired(required = false) TransactionPersistencePort transactionRepository,
                        @Value("${payment.order-expiry-minutes:15}") int orderExpiryMinutes) {
        this.orderRepository = orderRepository;
        this.gatewayRegistry = gatewayRegistry;
        this.pricingService = pricingService != null ? pricingService : new PricingService();
        this.idempotencyKeyRepository = idempotencyKeyRepository;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper().findAndRegisterModules();
        this.transactionRepository = transactionRepository;
        this.orderExpiryMinutes = orderExpiryMinutes;
    }

    public OrderService(OrderPersistencePort orderRepository,
                        PaymentGatewayRegistry gatewayRegistry,
                        PricingService pricingService,
                        IdempotencyPersistencePort idempotencyKeyRepository,
                        ObjectMapper objectMapper,
                        int orderExpiryMinutes) {
        this(orderRepository, gatewayRegistry, pricingService, idempotencyKeyRepository, objectMapper, null, orderExpiryMinutes);
    }

    public OrderService(OrderPersistencePort orderRepository,
                        PaymentGatewayRegistry gatewayRegistry,
                        PricingService pricingService,
                        int orderExpiryMinutes) {
        this(orderRepository, gatewayRegistry, pricingService, null, null, orderExpiryMinutes);
    }

    public OrderService(OrderPersistencePort orderRepository,
                        PaymentGatewayRegistry gatewayRegistry,
                        IdempotencyPersistencePort idempotencyKeyRepository,
                        ObjectMapper objectMapper,
                        int orderExpiryMinutes) {
        this(orderRepository, gatewayRegistry, new PricingService(), idempotencyKeyRepository, objectMapper, orderExpiryMinutes);
    }

    public OrderService(OrderPersistencePort orderRepository,
                        PaymentGatewayRegistry gatewayRegistry,
                        int orderExpiryMinutes) {
        this(orderRepository, gatewayRegistry, new PricingService(), null, null, orderExpiryMinutes);
    }

    public OrderService(OrderPersistencePort orderRepository, PaymentGatewayPort paymentGatewayPort,
                        int orderExpiryMinutes) {
        this(orderRepository, new PaymentGatewayRegistry(List.of(paymentGatewayPort)), new PricingService(), orderExpiryMinutes);
    }

    public OrderResponse createOrder(UUID userId, CreateOrderRequest request) {
        return createOrder(userId, request, null);
    }

    @Transactional
    public OrderResponse createOrder(UUID userId, CreateOrderRequest request, String idempotencyKey) {
        String normalizedIdempotencyKey = (idempotencyKey != null && !idempotencyKey.isBlank())
                ? idempotencyKey.trim()
                : null;

        String provider = request.paymentMethod() == null || request.paymentMethod().isBlank()
                ? "VIETQR"
                : request.paymentMethod().trim().toUpperCase(java.util.Locale.ROOT);

        String requestHash = null;
        if (normalizedIdempotencyKey != null && idempotencyKeyRepository != null) {
            requestHash = calculateRequestHash(userId, request, provider, request.amount());
            Optional<IdempotencyKey> existing = idempotencyKeyRepository
                    .findByKeyAndExpiresAtAfter(normalizedIdempotencyKey, Instant.now());
            if (existing.isPresent()) {
                IdempotencyKey keyRecord = existing.get();
                if (!keyRecord.getRequestHash().equals(requestHash)) {
                    throw new InvalidOrderStateException("Idempotency key collision with different request parameters");
                }
                try {
                    log.info("Idempotent request detected for key {}. Returning cached response.", normalizedIdempotencyKey);
                    return objectMapper.readValue(keyRecord.getResponseBody(), OrderResponse.class);
                } catch (JsonProcessingException e) {
                    log.warn("Failed to deserialize cached idempotency response for key: {}", normalizedIdempotencyKey, e);
                }
            }
        }

        // Server-side price validation to prevent price tampering
        BigDecimal verifiedAmount = pricingService.resolvePrice(request.itemType(), request.itemId());
        pricingService.validatePrice(request.itemType(), request.itemId(), request.amount());

        PaymentGatewayPort paymentGatewayPort = gatewayRegistry.get(provider);
        long orderCode = generateUniqueOrderCode();
        Instant now = Instant.now();
        Instant expiresAt = now.plus(orderExpiryMinutes, ChronoUnit.MINUTES);

        String description = request.description() != null && !request.description().isBlank()
                ? request.description()
                : "Thanh toan " + request.itemType().name();

        Order order = new Order(
                UUID.randomUUID(),
                orderCode,
                userId,
                request.itemType(),
                request.itemId(),
                verifiedAmount,
                "VND",
                description,
                OrderStatus.PENDING,
                null,
                null,
                expiresAt
        );
        order.setPaymentProvider(provider);

        order = orderRepository.saveOrder(order);
        log.info("Created local pending order: id={}, orderCode={}, amount={}",
                order.getId(), orderCode, order.getAmount());

        PaymentLinkCommand command = new PaymentLinkCommand(
                orderCode,
                verifiedAmount,
                description,
                request.returnUrl(),
                request.cancelUrl()
        );

        PaymentLinkResult result = paymentGatewayPort.createPaymentLink(command);

        order.setPaymentUrl(result.checkoutUrl());
        order.setQrCodeUrl(result.qrCode());
        order.setProviderOrderId(result.paymentLinkId());
        order = orderRepository.saveOrder(order);

        log.info("Payment link attached to order: orderCode={}, checkoutUrl={}",
                orderCode, result.checkoutUrl());

        OrderResponse response = OrderResponse.from(order);

        if (normalizedIdempotencyKey != null && idempotencyKeyRepository != null && requestHash != null) {
            try {
                String responseJson = objectMapper.writeValueAsString(response);
                IdempotencyKey record = new IdempotencyKey(
                        normalizedIdempotencyKey,
                        requestHash,
                        201,
                        responseJson,
                        Instant.now().plus(24, ChronoUnit.HOURS)
                );
                idempotencyKeyRepository.saveIdempotencyKey(record);
            } catch (JsonProcessingException e) {
                log.warn("Failed to cache idempotency record for key: {}", normalizedIdempotencyKey, e);
            }
        }

        return response;
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrderById(UUID orderId, UUID currentUserId, boolean isAdmin) {
        Order order = orderRepository.findOrderById(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Order with ID " + orderId + " not found"));

        if (!isAdmin && !order.getUserId().equals(currentUserId)) {
            throw new AccessDeniedException("You do not have permission to view this order");
        }

        return OrderResponse.from(order);
    }

    @Transactional(readOnly = true)
    public OrderStatusResponse getOrderStatus(UUID orderId, UUID currentUserId, boolean isAdmin) {
        Order order = orderRepository.findOrderById(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Order with ID " + orderId + " not found"));

        if (!isAdmin && !order.getUserId().equals(currentUserId)) {
            throw new AccessDeniedException("You do not have permission to view this order");
        }

        return OrderStatusResponse.from(order);
    }

    @Transactional
    public OrderResponse cancelOrder(UUID orderId, UUID currentUserId, boolean isAdmin, String cancellationReason) {
        Order order = orderRepository.findByIdWithLock(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Order with ID " + orderId + " not found"));

        if (!isAdmin && !order.getUserId().equals(currentUserId)) {
            throw new AccessDeniedException("You do not have permission to cancel this order");
        }

        if (order.getStatus() != OrderStatus.PENDING && order.getStatus() != OrderStatus.CREATED) {
            throw new InvalidOrderStateException("Chỉ có thể hủy đơn hàng ở trạng thái PENDING. Trạng thái hiện tại: " + order.getStatus());
        }

        try {
            PaymentGatewayPort gateway = gatewayRegistry.get(order.getPaymentProvider());
            gateway.cancelPaymentLink(order.getOrderCode(), cancellationReason != null ? cancellationReason : "User cancelled");
        } catch (Exception e) {
            log.warn("Failed to notify gateway of order cancellation: {}", e.getMessage());
        }

        order.setStatus(OrderStatus.CANCELLED);
        order = orderRepository.saveOrder(order);
        log.info("Order {} cancelled successfully by user {}", order.getOrderCode(), currentUserId);
        return OrderResponse.from(order);
    }

    @Transactional(readOnly = true)
    public Page<OrderResponse> getMyOrders(UUID userId, OrderStatus status, Pageable pageable) {
        Page<Order> orders = (status != null)
                ? orderRepository.findByUserIdAndStatusOrderByCreatedAtDesc(userId, status, pageable)
                : orderRepository.findByUserIdOrderByCreatedAtDesc(userId, pageable);
        return orders.map(OrderResponse::from);
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> getMyOrders(UUID userId) {
        return orderRepository.findByUserIdOrderByCreatedAtDesc(userId)
                .stream()
                .map(OrderResponse::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<OrderResponse> getAllOrdersForAdmin(OrderStatus status, UUID userId, String provider, Pageable pageable) {
        return orderRepository.findAllOrders(status, userId, provider, pageable).map(OrderResponse::from);
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentStatisticsResponse getPaymentStatistics() {
        BigDecimal totalRevenue = orderRepository.sumAmountByStatus(OrderStatus.PAID);
        long totalOrders = orderRepository.countOrders();
        long paidOrders = orderRepository.countOrdersByStatus(OrderStatus.PAID);
        long pendingOrders = orderRepository.countOrdersByStatus(OrderStatus.PENDING);
        long cancelledOrders = orderRepository.countOrdersByStatus(OrderStatus.CANCELLED);
        long failedOrders = orderRepository.countOrdersByStatus(OrderStatus.FAILED);
        long refundedOrders = orderRepository.countOrdersByStatus(OrderStatus.REFUNDED);
        long refundPendingOrders = orderRepository.countOrdersByStatus(OrderStatus.REFUND_PENDING);

        Map<String, BigDecimal> revenueByProvider = new HashMap<>();
        List<Object[]> rows = orderRepository.sumRevenueByProvider();
        if (rows != null) {
            for (Object[] row : rows) {
                if (row.length >= 2 && row[0] != null) {
                    revenueByProvider.put(row[0].toString(), (BigDecimal) row[1]);
                }
            }
        }

        return new PaymentStatisticsResponse(
                totalRevenue,
                totalOrders,
                paidOrders,
                pendingOrders,
                cancelledOrders,
                failedOrders,
                refundedOrders,
                refundPendingOrders,
                revenueByProvider
        );
    }

    @Override
    @Transactional(readOnly = true)
    public List<TransactionResponse> getOrderTransactions(UUID orderId, UUID currentUserId, boolean isAdmin) {
        Order order = orderRepository.findOrderById(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Order not found: " + orderId));

        if (!isAdmin && !order.getUserId().equals(currentUserId)) {
            throw new AccessDeniedException("You do not have permission to view transactions for this order");
        }

        if (transactionRepository == null) {
            return List.of();
        }

        return transactionRepository.findByOrderIdOrderByCreatedAtDesc(orderId).stream()
                .map(tx -> new TransactionResponse(
                        tx.getId(),
                        tx.getOrder() != null ? tx.getOrder().getId() : orderId,
                        tx.getProvider(),
                        tx.getProviderTxnId(),
                        tx.getProviderOrderId(),
                        tx.getAmount(),
                        tx.getCurrency(),
                        tx.getStatus(),
                        tx.getCreatedAt()
                ))
                .toList();
    }

    private long generateUniqueOrderCode() {
        long epochSeconds = Math.max(0, Instant.now().getEpochSecond() - EPOCH_2024_01_01);
        int randomPart = secureRandom.nextInt(10_000, 100_000);
        long code = epochSeconds * 100_000L + randomPart;

        int attempts = 0;
        while (orderRepository.findByOrderCode(code).isPresent() && attempts < 5) {
            randomPart = secureRandom.nextInt(10_000, 100_000);
            code = epochSeconds * 100_000L + randomPart;
            attempts++;
        }
        return code;
    }

    private String calculateRequestHash(UUID userId, CreateOrderRequest request, String provider, BigDecimal amount) {
        String raw = userId + "|" + request.itemType() + "|" + request.itemId() + "|"
                + amount + "|" + provider;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not found", e);
        }
    }
}
