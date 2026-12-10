package com.searchjob.payment.application.service;

import com.searchjob.payment.application.port.in.PaymentWebhookUseCase;
import com.searchjob.payment.application.port.out.EventPayloadSerializerPort;
import com.searchjob.payment.application.port.out.OrderPersistencePort;
import com.searchjob.payment.application.port.out.OutboxPersistencePort;
import com.searchjob.payment.application.port.out.PaymentGatewayPort;
import com.searchjob.payment.application.port.out.PaymentGatewayResolverPort;
import com.searchjob.payment.application.port.out.TransactionPersistencePort;
import com.searchjob.payment.application.port.out.TransactionPort;
import com.searchjob.payment.domain.exception.AmountMismatchException;
import com.searchjob.payment.domain.exception.InvalidSignatureException;
import com.searchjob.payment.domain.exception.OrderNotFoundException;
import com.searchjob.payment.domain.exception.PaymentGatewayException;
import com.searchjob.payment.domain.exception.WebhookSecurityException;
import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import com.searchjob.payment.domain.model.OutboxEvent;
import com.searchjob.payment.domain.model.PaymentWebhookNotification;
import com.searchjob.payment.domain.model.Transaction;
import com.searchjob.payment.domain.model.TransactionStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Pure application service verifying payment webhooks and updating orders/transactions atomically. */
public class PaymentWebhookApplicationService implements PaymentWebhookUseCase {

    private static final Logger log = LoggerFactory.getLogger(PaymentWebhookApplicationService.class);
    private static final Set<String> VNPAY_COMPAT_ALIASES = Set.of("VNPAY", "VIETQR", "BANK", "BANK_QR", "PAYOS");
    private static final long DEFAULT_EXPIRY_GRACE_SECONDS = 300L;

    private final OrderPersistencePort orderRepository;
    private final TransactionPersistencePort transactionRepository;
    private final OutboxPersistencePort outboxRepository;
    private final WebhookAuditApplicationService webhookAuditService;
    private final PaymentGatewayResolverPort gatewayResolver;
    private final EventPayloadSerializerPort payloadSerializer;
    private final TransactionPort transactionPort;
    private final Set<String> allowedIps;
    private final long replayWindowSeconds;
    private final long expiryGraceSeconds;

    public PaymentWebhookApplicationService(OrderPersistencePort orderRepository,
                                            TransactionPersistencePort transactionRepository,
                                            OutboxPersistencePort outboxRepository,
                                            WebhookAuditApplicationService webhookAuditService,
                                            PaymentGatewayResolverPort gatewayResolver,
                                            EventPayloadSerializerPort payloadSerializer,
                                            TransactionPort transactionPort) {
        this(orderRepository, transactionRepository, outboxRepository, webhookAuditService,
                gatewayResolver, payloadSerializer, transactionPort,
                Set.of(), 0L, DEFAULT_EXPIRY_GRACE_SECONDS);
    }

    public PaymentWebhookApplicationService(OrderPersistencePort orderRepository,
                                            TransactionPersistencePort transactionRepository,
                                            OutboxPersistencePort outboxRepository,
                                            WebhookAuditApplicationService webhookAuditService,
                                            PaymentGatewayResolverPort gatewayResolver,
                                            EventPayloadSerializerPort payloadSerializer,
                                            TransactionPort transactionPort,
                                            Set<String> allowedIps,
                                            long replayWindowSeconds,
                                            long expiryGraceSeconds) {
        this.orderRepository = orderRepository;
        this.transactionRepository = transactionRepository;
        this.outboxRepository = outboxRepository;
        this.webhookAuditService = webhookAuditService;
        this.gatewayResolver = gatewayResolver;
        this.payloadSerializer = payloadSerializer;
        this.transactionPort = transactionPort != null ? transactionPort : TransactionPort.direct();
        this.allowedIps = allowedIps != null ? Set.copyOf(allowedIps) : Set.of();
        this.replayWindowSeconds = Math.max(0L, replayWindowSeconds);
        this.expiryGraceSeconds = Math.max(0L, expiryGraceSeconds);
    }

    @Override
    public void processVnpayWebhook(String rawPayload, String headersJson, String ipAddress) {
        processWebhook("VNPAY", rawPayload, headersJson, ipAddress);
    }

    @Override
    public void processWebhook(String provider, String rawPayload, String headersJson, String ipAddress) {
        String normalizedProvider = provider.trim().toUpperCase(Locale.ROOT);
        verifyAllowedIp(normalizedProvider, headersJson, rawPayload, ipAddress);

        PaymentGatewayPort gateway = gatewayResolver.get(normalizedProvider);
        PaymentWebhookNotification notification;
        try {
            notification = gateway.parseAndVerifyWebhook(rawPayload, headersJson);
            verifyReplayTimestamp(notification);
        } catch (InvalidSignatureException e) {
            recordAuditLog(normalizedProvider, headersJson, rawPayload, false, ipAddress);
            throw e;
        }
        recordAuditLog(normalizedProvider, headersJson, rawPayload, true, ipAddress);
        transactionPort.inTransaction(() -> processNotification(normalizedProvider, notification, rawPayload, true));
    }

    @Override
    public void processTrustedNotification(String provider, PaymentWebhookNotification notification, String rawPayload) {
        String normalizedProvider = provider.trim().toUpperCase(Locale.ROOT);
        transactionPort.inTransaction(() -> processNotification(normalizedProvider, notification, rawPayload, false));
    }

    private void verifyAllowedIp(String provider, String headersJson, String rawPayload, String ipAddress) {
        if (allowedIps.isEmpty()) {
            return;
        }
        String candidateIp = ipAddress != null ? ipAddress.trim() : "";
        if (!allowedIps.contains(candidateIp)) {
            recordAuditLog(provider, headersJson, rawPayload, false, ipAddress);
            throw new WebhookSecurityException("Webhook request rejected from non-allowlisted IP: " + candidateIp);
        }
    }

    private void verifyReplayTimestamp(PaymentWebhookNotification notification) {
        if (replayWindowSeconds <= 0 || notification.eventTimestamp() == null) {
            return;
        }
        long ageSeconds = Math.abs(Duration.between(notification.eventTimestamp(), Instant.now()).getSeconds());
        if (ageSeconds > replayWindowSeconds) {
            throw new InvalidSignatureException(
                    "Webhook timestamp outside replay tolerance window (" + ageSeconds + "s > " + replayWindowSeconds + "s)");
        }
    }

    private void recordAuditLog(String provider, String headersJson, String rawPayload,
                                boolean signatureValid, String ipAddress) {
        if (webhookAuditService != null) {
            webhookAuditService.recordAuditLog(provider, headersJson, rawPayload, signatureValid, ipAddress);
        }
    }

    private void processNotification(String provider,
                                     PaymentWebhookNotification notification,
                                     String rawPayload,
                                     boolean fromLiveWebhook) {
        Order order = orderRepository.findByOrderCodeWithLock(notification.orderCode())
                .orElseThrow(() -> new OrderNotFoundException(
                        "Không tìm thấy đơn hàng với orderCode: " + notification.orderCode()));

        if (!matchesProvider(provider, order.getPaymentProvider())) {
            throw new PaymentGatewayException("Webhook provider does not match the order payment provider");
        }
        verifyProviderOrderReference(order, notification);
        verifyAmountMatches(order, provider, notification);

        String providerTxnId = hasText(notification.providerTransactionId())
                ? notification.providerTransactionId().trim()
                : provider + "-" + order.getOrderCode() + "-" + System.currentTimeMillis();

        if (isDuplicateTransaction(provider, providerTxnId, order, notification.successful())) {
            log.info("Duplicate webhook skipped idempotently for orderCode={}, providerTxnId={}",
                    order.getOrderCode(), providerTxnId);
            return;
        }

        OrderStatus currentStatus = order.getStatus();
        if (currentStatus == OrderStatus.PAID) {
            log.info("Order {} is already PAID. Duplicate webhook skipped idempotently.", order.getOrderCode());
            return;
        }
        if (currentStatus == OrderStatus.REFUNDED || currentStatus == OrderStatus.REFUND_PENDING) {
            log.info("Order {} is already in status {}. Ignoring duplicate/late webhook.",
                    order.getOrderCode(), currentStatus);
            return;
        }

        if (!notification.successful()) {
            handleFailedOrExpiredNotification(order, provider, notification, providerTxnId, rawPayload);
            return;
        }

        boolean expiredClosed = currentStatus == OrderStatus.EXPIRED || currentStatus == OrderStatus.CANCELLED;
        boolean expiredPendingGrace = fromLiveWebhook
                && currentStatus == OrderStatus.PENDING
                && order.isExpiredAt(Instant.now().minusSeconds(expiryGraceSeconds));

        if (expiredClosed || expiredPendingGrace) {
            handleLatePaymentAfterExpiryOrClose(order, provider, notification, providerTxnId, rawPayload);
            return;
        }

        handleSuccessfulPayment(order, provider, notification, providerTxnId, rawPayload);
    }

    private void verifyProviderOrderReference(Order order, PaymentWebhookNotification notification) {
        if (hasText(order.getProviderOrderId()) && hasText(notification.providerOrderId())
                && !order.getProviderOrderId().trim().equals(notification.providerOrderId().trim())) {
            log.error("SECURITY ALERT [PROVIDER_ORDER_MISMATCH]: orderCode={}, expectedProviderOrderId={}, received={}",
                    order.getOrderCode(), order.getProviderOrderId(), notification.providerOrderId());
            throw new PaymentGatewayException("Webhook providerOrderId does not match the order reference");
        }
    }

    private void verifyAmountMatches(Order order, String provider, PaymentWebhookNotification notification) {
        if (notification.successful() && notification.amount() == null) {
            log.error("SECURITY ALERT [MISSING_AMOUNT]: orderCode={}, provider={}, providerTxnId={}",
                    order.getOrderCode(), provider, notification.providerTransactionId());
            throw new AmountMismatchException("Webhook amount is missing for order " + order.getOrderCode());
        }
        if (notification.amount() != null && notification.amount().compareTo(order.getAmount()) != 0) {
            log.error("SECURITY ALERT [AMOUNT_MISMATCH]: orderCode={}, provider={}, providerTxnId={}, expectedAmount={}, receivedAmount={}",
                    order.getOrderCode(), provider, notification.providerTransactionId(),
                    order.getAmount(), notification.amount());
            throw new AmountMismatchException("Webhook amount does not match the order amount");
        }
    }

    private boolean isDuplicateTransaction(String provider, String providerTxnId, Order order, boolean successful) {
        Optional<Transaction> existingTxn = transactionRepository.findByProviderAndProviderTxnId(provider, providerTxnId);
        if (existingTxn.isEmpty()) {
            return false;
        }
        TransactionStatus existingStatus = existingTxn.get().getStatus();
        if (successful && existingStatus == TransactionStatus.SUCCESS) {
            return true;
        }
        if (!successful && existingStatus == TransactionStatus.FAILED && order.getStatus() == OrderStatus.FAILED) {
            return true;
        }
        return order.getStatus() == OrderStatus.PAID
                || order.getStatus() == OrderStatus.REFUNDED
                || order.getStatus() == OrderStatus.REFUND_PENDING;
    }

    private void handleFailedOrExpiredNotification(Order order, String provider, PaymentWebhookNotification notification,
                                                   String providerTxnId, String rawPayload) {
        if (order.getStatus() == OrderStatus.FAILED) {
            log.info("Order {} is already FAILED. Duplicate failed webhook skipped idempotently.", order.getOrderCode());
            return;
        }
        if (order.getStatus() == OrderStatus.EXPIRED || order.getStatus() == OrderStatus.CANCELLED) {
            log.info("Order {} is already {}. Recording skipped failure notification.",
                    order.getOrderCode(), order.getStatus());
            return;
        }
        handleFailedPayment(order, provider, notification, providerTxnId, rawPayload);
    }

    private void handleLatePaymentAfterExpiryOrClose(Order order,
                                                     String provider,
                                                     PaymentWebhookNotification notification,
                                                     String providerTxnId,
                                                     String rawPayload) {
        OrderStatus previousStatus = order.getStatus();
        log.error("OPS ALERT [LATE_PAYMENT_AFTER_CLOSE]: Received successful payment webhook for {} order {} (expiresAt={}). "
                        + "Marking REFUND_PENDING without activating subscription.",
                previousStatus, order.getOrderCode(), order.getExpiresAt());

        order.markRefundPending();
        orderRepository.saveOrder(order);

        BigDecimal txnAmount = notification.amount() != null ? notification.amount() : order.getAmount();
        Transaction lateTxn = new Transaction(
                UUID.randomUUID(),
                order.getId(),
                provider,
                providerTxnId,
                notification.providerOrderId(),
                txnAmount,
                order.getCurrency(),
                TransactionStatus.SUCCESS,
                "[LATE_PAYMENT_AFTER_" + previousStatus + "] " + rawPayload
        );
        transactionRepository.saveTransaction(lateTxn);
    }

    private boolean matchesProvider(String webhookProvider, String orderProvider) {
        if (webhookProvider.equalsIgnoreCase(orderProvider)) {
            return true;
        }
        return VNPAY_COMPAT_ALIASES.contains(webhookProvider.toUpperCase(Locale.ROOT))
                && VNPAY_COMPAT_ALIASES.contains(orderProvider.toUpperCase(Locale.ROOT));
    }

    private void handleSuccessfulPayment(Order order, String provider, PaymentWebhookNotification notification,
                                         String providerTxnId, String rawPayload) {
        log.info("Marking order {} as PAID. Amount: {}", order.getOrderCode(), notification.amount());

        order.markPaid();
        orderRepository.saveOrder(order);

        BigDecimal txnAmount = notification.amount() != null ? notification.amount() : order.getAmount();
        Transaction transaction = new Transaction(
                UUID.randomUUID(),
                order.getId(),
                provider,
                providerTxnId,
                notification.providerOrderId(),
                txnAmount,
                order.getCurrency(),
                TransactionStatus.SUCCESS,
                rawPayload
        );
        transactionRepository.saveTransaction(transaction);

        String payloadJson = payloadSerializer.serializePaymentCompleted(order, transaction);
        outboxRepository.saveOutboxEvent(new OutboxEvent("Order", order.getId().toString(), "payment.completed", payloadJson));
        log.info("Transaction & Outbox event recorded for order {}", order.getOrderCode());
    }

    private void handleFailedPayment(Order order, String provider, PaymentWebhookNotification notification,
                                     String providerTxnId, String rawPayload) {
        log.warn("Payment failed for order {}", order.getOrderCode());

        order.markFailed();
        orderRepository.saveOrder(order);

        BigDecimal txnAmount = notification.amount() != null ? notification.amount() : order.getAmount();
        Transaction transaction = new Transaction(
                UUID.randomUUID(),
                order.getId(),
                provider,
                providerTxnId,
                notification.providerOrderId(),
                txnAmount,
                order.getCurrency(),
                TransactionStatus.FAILED,
                rawPayload
        );
        transactionRepository.saveTransaction(transaction);

        String payloadJson = payloadSerializer.serializePaymentFailed(
                order, "PAYMENT_FAILED", "Payment failed or rejected by provider");
        outboxRepository.saveOutboxEvent(new OutboxEvent("Order", order.getId().toString(), "payment.failed", payloadJson));
        log.info("PaymentFailedEvent saved to Outbox for order {}", order.getOrderCode());
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
