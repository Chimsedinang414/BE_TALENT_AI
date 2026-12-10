package com.searchjob.payment.application.service;

import com.searchjob.payment.application.port.in.CreateOrderCommand;
import com.searchjob.payment.application.port.in.OrderUseCases;
import com.searchjob.payment.application.port.in.PricingUseCase;
import com.searchjob.payment.application.port.out.EventPayloadSerializerPort;
import com.searchjob.payment.application.port.out.IdempotencyPersistencePort;
import com.searchjob.payment.application.port.out.OrderPersistencePort;
import com.searchjob.payment.application.port.out.PaymentGatewayPort;
import com.searchjob.payment.application.port.out.PaymentGatewayResolverPort;
import com.searchjob.payment.application.port.out.TransactionPersistencePort;
import com.searchjob.payment.application.port.out.TransactionPort;
import com.searchjob.payment.domain.exception.ConcurrentRequestException;
import com.searchjob.payment.domain.exception.InvalidOrderStateException;
import com.searchjob.payment.domain.exception.OrderNotFoundException;
import com.searchjob.payment.domain.model.IdempotencyRecord;
import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import com.searchjob.payment.domain.model.PageQuery;
import com.searchjob.payment.domain.model.PagedResult;
import com.searchjob.payment.domain.model.PaymentLinkCommand;
import com.searchjob.payment.domain.model.PaymentLinkResult;
import com.searchjob.payment.domain.model.PaymentStatistics;
import com.searchjob.payment.domain.model.Transaction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Pure application service orchestrating payment order creation, querying, cancellation, and stats. */
public class OrderApplicationService implements OrderUseCases {

    private static final Logger log = LoggerFactory.getLogger(OrderApplicationService.class);
    private static final long EPOCH_2024_01_01 = 1704067200L;

    private final OrderPersistencePort orderRepository;
    private final PaymentGatewayResolverPort gatewayResolver;
    private final PricingUseCase pricingUseCase;
    private final IdempotencyPersistencePort idempotencyRepository;
    private final TransactionPersistencePort transactionRepository;
    private final EventPayloadSerializerPort payloadSerializer;
    private final TransactionPort transactionPort;
    private final int orderExpiryMinutes;
    private com.searchjob.payment.application.port.out.CompanyOwnershipPort companyOwnership;
    private com.searchjob.payment.application.port.out.SubscriptionPlanCatalogPort planCatalog;
    private final SecureRandom secureRandom = new SecureRandom();

    public OrderApplicationService(OrderPersistencePort orderRepository,
                                   PaymentGatewayResolverPort gatewayResolver,
                                   PricingUseCase pricingUseCase,
                                   IdempotencyPersistencePort idempotencyRepository,
                                   TransactionPersistencePort transactionRepository,
                                   EventPayloadSerializerPort payloadSerializer,
                                   TransactionPort transactionPort,
                                   int orderExpiryMinutes) {
        this.orderRepository = orderRepository;
        this.gatewayResolver = gatewayResolver;
        this.pricingUseCase = pricingUseCase != null ? pricingUseCase : new PricingApplicationService();
        this.idempotencyRepository = idempotencyRepository;
        this.transactionRepository = transactionRepository;
        this.payloadSerializer = payloadSerializer;
        this.transactionPort = transactionPort != null ? transactionPort : TransactionPort.direct();
        this.orderExpiryMinutes = orderExpiryMinutes;
    }

    public OrderApplicationService withCompanyCatalog(
            com.searchjob.payment.application.port.out.CompanyOwnershipPort ownership,
            com.searchjob.payment.application.port.out.SubscriptionPlanCatalogPort catalog) {
        this.companyOwnership = java.util.Objects.requireNonNull(ownership);
        this.planCatalog = java.util.Objects.requireNonNull(catalog);
        return this;
    }

    @Override
    public Order createOrder(CreateOrderCommand command) {
        UUID companyId = companyOwnership != null ? companyOwnership.requireOwnedCompany(command.userId()) : null;
        String normalizedKey = normalizeIdempotencyKey(command.idempotencyKey());
        String provider = resolveProvider(command.paymentMethod());

        String requestHash = null;
        boolean keyClaimed = false;
        if (normalizedKey != null && idempotencyRepository != null) {
            requestHash = calculateRequestHash(command, provider, companyId);
            Optional<Order> existingOrThrow = tryClaimOrResolveIdempotentOrder(normalizedKey, requestHash);
            if (existingOrThrow.isPresent()) {
                return existingOrThrow.get();
            }
            keyClaimed = true;
        }

        Order pendingOrder = null;
        try {
            com.searchjob.payment.domain.model.PurchasedPlan terms =
                    planCatalog != null && command.itemType() == com.searchjob.payment.domain.model.ItemType.SUBSCRIPTION
                            ? planCatalog.planForPurchase(command.itemId()) : null;
            BigDecimal verifiedAmount = terms != null ? terms.price()
                    : pricingUseCase.resolvePrice(command.itemType(), command.itemId());
            if (command.amount() != null && command.amount().compareTo(verifiedAmount) != 0)
                throw new com.searchjob.payment.domain.exception.PaymentException("PRICE_MISMATCH", "Price tampering detected: amount does not match current plan price");

            PaymentGatewayPort gateway = gatewayResolver.get(provider);
            long orderCode = generateUniqueOrderCode();
            Instant expiresAt = Instant.now().plus(orderExpiryMinutes, ChronoUnit.MINUTES);
            String description = (command.description() != null && !command.description().isBlank())
                    ? command.description()
                    : "Thanh toan " + command.itemType().name();

            Order draft = new Order(
                    UUID.randomUUID(),
                    orderCode,
                    command.userId(),
                    command.itemType(),
                    command.itemId(),
                    verifiedAmount,
                    "VND",
                    description,
                    OrderStatus.PENDING,
                    null,
                    null,
                    expiresAt
            );
            draft.setPaymentProvider(provider);
            draft.setUserEmail(command.userEmail());
            draft.setCompanyId(companyId);
            draft.setPlanSnapshot(terms);

            pendingOrder = transactionPort.inTransaction(() -> orderRepository.saveOrder(draft));
            log.info("Created local pending order: id={}, orderCode={}, amount={}",
                    pendingOrder.getId(), orderCode, pendingOrder.getAmount());

            // Perform external PSP HTTP call outside DB transactions so database connections stay free.
            PaymentLinkResult result = gateway.createPaymentLink(new PaymentLinkCommand(
                    orderCode, verifiedAmount, description, command.returnUrl(), command.cancelUrl()));

            final Order createdOrder = pendingOrder;
            final String keyForCache = normalizedKey;
            final String hashForCache = requestHash;
            return transactionPort.inTransaction(() -> {
                createdOrder.attachPaymentLink(
                        result.checkoutUrl(),
                        result.qrCode(),
                        result.paymentLinkId(),
                        command.mobileClient() ? result.appToAppToken() : null);
                Order saved = orderRepository.saveOrder(createdOrder);
                log.info("Payment link attached to order: orderCode={}, providerOrderId={}",
                        saved.getOrderCode(), saved.getProviderOrderId());
                cacheIdempotentOrder(keyForCache, hashForCache, saved);
                return saved;
            });
        } catch (RuntimeException ex) {
            cleanupFailedOrderCreation(pendingOrder, normalizedKey, keyClaimed);
            throw ex;
        }
    }

    @Override
    public int purgeExpiredIdempotencyKeys() {
        if (idempotencyRepository == null) {
            return 0;
        }
        int deleted = transactionPort.inTransaction(() -> idempotencyRepository.purgeExpiredKeys(Instant.now()));
        if (deleted > 0) {
            log.info("Purged {} expired idempotency key records", deleted);
        }
        return deleted;
    }

    private Optional<Order> tryClaimOrResolveIdempotentOrder(String normalizedKey, String requestHash) {
        return transactionPort.inNewTransaction(() -> {
            IdempotencyRecord placeholder = new IdempotencyRecord(
                    normalizedKey, requestHash, 102, null, Instant.now().plus(24, ChronoUnit.HOURS));
            boolean claimed = idempotencyRepository.tryClaimKey(placeholder);
            if (claimed) {
                return Optional.empty();
            }

            Optional<Order> cached = findCachedIdempotentOrder(normalizedKey, requestHash);
            if (cached.isPresent()) {
                return cached;
            }

            // Re-try claiming once if another thread just released an aborted key between INSERT and SELECT.
            if (idempotencyRepository.tryClaimKey(placeholder)) {
                return Optional.empty();
            }
            throw new ConcurrentRequestException(
                    "Yêu cầu thanh toán với Idempotency-Key này đang được xử lý, vui lòng thử lại sau giây lát");
        });
    }

    private void cleanupFailedOrderCreation(Order pendingOrder, String normalizedKey, boolean keyClaimed) {
        if (pendingOrder == null && !keyClaimed) {
            return;
        }
        final UUID failedOrderId = pendingOrder != null ? pendingOrder.getId() : null;
        try {
            transactionPort.inTransaction(() -> {
                if (failedOrderId != null) {
                    orderRepository.findByIdWithLock(failedOrderId).ifPresent(locked -> {
                        if (locked.getStatus() == OrderStatus.PENDING) {
                            locked.markFailed();
                            orderRepository.saveOrder(locked);
                        }
                    });
                }
                if (keyClaimed && normalizedKey != null && idempotencyRepository != null) {
                    idempotencyRepository.releaseKey(normalizedKey);
                }
                return null;
            });
        } catch (RuntimeException cleanupEx) {
            log.warn("Failed cleanup after order creation error (orderId={}): {}", failedOrderId, cleanupEx.getMessage());
        }
    }

    @Override
    public Order getOrderById(UUID orderId, UUID currentUserId, boolean isAdmin) {
        return transactionPort.inTransaction(() -> {
            Order order = loadOrder(orderId);
            order.assertOwnedBy(currentUserId, isAdmin, "You do not have permission to view this order");
            return order;
        });
    }

    @Override
    public Order getOrderStatus(UUID orderId, UUID currentUserId, boolean isAdmin) {
        return getOrderById(orderId, currentUserId, isAdmin);
    }

    @Override
    public Optional<Order> findOrderByOrderCode(Long orderCode) {
        if (orderCode == null) {
            return Optional.empty();
        }
        return transactionPort.inTransaction(() -> orderRepository.findByOrderCode(orderCode));
    }

    @Override
    public Order cancelOrder(UUID orderId, UUID currentUserId, boolean isAdmin, String cancellationReason) {
        return transactionPort.inTransaction(() -> {
            Order order = orderRepository.findByIdWithLock(orderId)
                    .orElseThrow(() -> new OrderNotFoundException("Order with ID " + orderId + " not found"));
            order.assertOwnedBy(currentUserId, isAdmin, "You do not have permission to cancel this order");
            order.cancel();

            notifyGatewayCancellation(order, cancellationReason);

            Order saved = orderRepository.saveOrder(order);
            log.info("Order {} cancelled successfully by user {}", saved.getOrderCode(), currentUserId);
            return saved;
        });
    }

    @Override
    public PagedResult<Order> getMyOrders(UUID userId, OrderStatus status, PageQuery pageQuery) {
        return transactionPort.inTransaction(() -> status != null
                ? orderRepository.findByUserIdAndStatusOrderByCreatedAtDesc(userId, status, pageQuery)
                : orderRepository.findByUserIdOrderByCreatedAtDesc(userId, pageQuery));
    }

    @Override
    public List<Order> getMyOrders(UUID userId) {
        return transactionPort.inTransaction(() -> orderRepository.findByUserIdOrderByCreatedAtDesc(userId));
    }

    @Override
    public PagedResult<Order> getAllOrdersForAdmin(OrderStatus status, UUID userId, String provider, PageQuery pageQuery) {
        return transactionPort.inTransaction(() -> orderRepository.findAllOrders(status, userId, provider, pageQuery));
    }

    @Override
    public PaymentStatistics getPaymentStatistics() {
        return transactionPort.inTransaction(() -> new PaymentStatistics(
                orderRepository.sumAmountByStatus(OrderStatus.PAID),
                orderRepository.countOrders(),
                orderRepository.countOrdersByStatus(OrderStatus.PAID),
                orderRepository.countOrdersByStatus(OrderStatus.PENDING),
                orderRepository.countOrdersByStatus(OrderStatus.CANCELLED),
                orderRepository.countOrdersByStatus(OrderStatus.FAILED),
                orderRepository.countOrdersByStatus(OrderStatus.REFUNDED),
                orderRepository.countOrdersByStatus(OrderStatus.REFUND_PENDING),
                orderRepository.sumRevenueByProvider()
        ));
    }

    @Override
    public List<Transaction> getOrderTransactions(UUID orderId, UUID currentUserId, boolean isAdmin) {
        return transactionPort.inTransaction(() -> {
            Order order = orderRepository.findOrderById(orderId)
                    .orElseThrow(() -> new OrderNotFoundException("Order not found: " + orderId));
            order.assertOwnedBy(currentUserId, isAdmin, "You do not have permission to view transactions for this order");
            if (transactionRepository == null) {
                return List.of();
            }
            return transactionRepository.findByOrderIdOrderByCreatedAtDesc(orderId);
        });
    }

    private Order loadOrder(UUID orderId) {
        return orderRepository.findOrderById(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Order with ID " + orderId + " not found"));
    }

    private Optional<Order> findCachedIdempotentOrder(String normalizedKey, String requestHash) {
        Optional<IdempotencyRecord> existing = idempotencyRepository.findByKeyAndExpiresAtAfter(normalizedKey, Instant.now());
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        IdempotencyRecord keyRecord = existing.get();
        if (!keyRecord.getRequestHash().equals(requestHash)) {
            throw new InvalidOrderStateException("Idempotency key collision with different request parameters");
        }
        if (keyRecord.getResponseStatus() == 102 || keyRecord.getResponseBody() == null) {
            throw new ConcurrentRequestException(
                    "Yêu cầu thanh toán với Idempotency-Key này đang được xử lý, vui lòng thử lại sau giây lát");
        }
        if (payloadSerializer == null) {
            return Optional.empty();
        }
        Optional<Order> deserialized = payloadSerializer.deserializeOrderSnapshot(keyRecord.getResponseBody());
        if (deserialized.isPresent()) {
            log.info("Idempotent request detected for key {}. Returning cached response.", normalizedKey);
        } else {
            log.warn("Failed to deserialize cached idempotency response for key: {}", normalizedKey);
        }
        return deserialized;
    }

    private void cacheIdempotentOrder(String normalizedKey, String requestHash, Order order) {
        if (normalizedKey == null || idempotencyRepository == null || requestHash == null || payloadSerializer == null) {
            return;
        }
        try {
            String responseJson = payloadSerializer.serializeOrderSnapshot(order);
            IdempotencyRecord record = new IdempotencyRecord(
                    normalizedKey, requestHash, 201, responseJson, Instant.now().plus(24, ChronoUnit.HOURS));
            idempotencyRepository.saveIdempotencyKey(record);
        } catch (RuntimeException e) {
            log.warn("Failed to cache idempotency record for key: {}", normalizedKey, e);
        }
    }

    private void notifyGatewayCancellation(Order order, String cancellationReason) {
        try {
            PaymentGatewayPort gateway = gatewayResolver.get(order.getPaymentProvider());
            gateway.cancelPaymentLink(
                    order.getOrderCode(),
                    cancellationReason != null ? cancellationReason : "User cancelled");
        } catch (Exception e) {
            log.warn("Failed to notify gateway of order cancellation: {}", e.getMessage());
        }
    }

    private String normalizeIdempotencyKey(String key) {
        return (key != null && !key.isBlank()) ? key.trim() : null;
    }

    private static final java.util.Set<String> VNPAY_LEGACY_ALIASES =
            java.util.Set.of("VIETQR", "BANK", "BANK_QR", "PAYOS");

    private String resolveProvider(String paymentMethod) {
        if (paymentMethod == null || paymentMethod.isBlank()) {
            return "VNPAY";
        }
        String normalized = paymentMethod.trim().toUpperCase(Locale.ROOT);
        return VNPAY_LEGACY_ALIASES.contains(normalized) ? "VNPAY" : normalized;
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

    private String calculateRequestHash(CreateOrderCommand command, String provider, UUID companyId) {
        String raw = command.userId() + "|" + command.itemType() + "|" + command.itemId() + "|"
                + command.amount() + "|" + provider
                + (companyId != null ? "|" + companyId : "")
                + (command.mobileClient() ? "|MOBILE_APP" : "");
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not found", e);
        }
    }
}
