package com.searchjob.payment.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.dto.event.PaymentCompletedEvent;
import com.searchjob.payment.dto.event.PaymentFailedEvent;
import com.searchjob.payment.entity.Order;
import com.searchjob.payment.entity.OrderStatus;
import com.searchjob.payment.entity.OutboxEvent;
import com.searchjob.payment.entity.Transaction;
import com.searchjob.payment.entity.TransactionStatus;
import com.searchjob.payment.entity.WebhookLog;
import com.searchjob.payment.exception.InvalidSignatureException;
import com.searchjob.payment.exception.OrderNotFoundException;
import com.searchjob.payment.exception.PaymentGatewayException;
import com.searchjob.payment.gateway.PaymentGatewayPort;
import com.searchjob.payment.gateway.PaymentGatewayRegistry;
import com.searchjob.payment.gateway.PaymentWebhookNotification;
import com.searchjob.payment.application.port.in.PaymentWebhookUseCase;
import com.searchjob.payment.application.port.out.OrderPersistencePort;
import com.searchjob.payment.application.port.out.OutboxPersistencePort;
import com.searchjob.payment.application.port.out.TransactionPersistencePort;
import com.searchjob.payment.application.port.out.WebhookAuditPersistencePort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class PaymentWebhookService implements PaymentWebhookUseCase {

    private static final Logger log = LoggerFactory.getLogger(PaymentWebhookService.class);
    private static final Set<String> VIETQR_ALIASES = Set.of("VIETQR", "BANK", "BANK_QR", "PAYOS");

    private final OrderPersistencePort orderRepository;
    private final TransactionPersistencePort transactionRepository;
    private final OutboxPersistencePort outboxRepository;
    private final WebhookAuditPersistencePort webhookLogRepository;
    private final WebhookAuditLogService webhookAuditLogService;
    private final PaymentGatewayRegistry gatewayRegistry;
    private final ObjectMapper objectMapper;

    @Autowired
    public PaymentWebhookService(OrderPersistencePort orderRepository,
                                 TransactionPersistencePort transactionRepository,
                                 OutboxPersistencePort outboxRepository,
                                 WebhookAuditPersistencePort webhookLogRepository,
                                 @Autowired(required = false) WebhookAuditLogService webhookAuditLogService,
                                 PaymentGatewayRegistry gatewayRegistry,
                                 ObjectMapper objectMapper) {
        this.orderRepository = orderRepository;
        this.transactionRepository = transactionRepository;
        this.outboxRepository = outboxRepository;
        this.webhookLogRepository = webhookLogRepository;
        this.webhookAuditLogService = webhookAuditLogService;
        this.gatewayRegistry = gatewayRegistry;
        this.objectMapper = objectMapper;
    }

    public PaymentWebhookService(OrderPersistencePort orderRepository,
                                 TransactionPersistencePort transactionRepository,
                                 OutboxPersistencePort outboxRepository,
                                 WebhookAuditPersistencePort webhookLogRepository,
                                 PaymentGatewayRegistry gatewayRegistry,
                                 ObjectMapper objectMapper) {
        this(orderRepository, transactionRepository, outboxRepository, webhookLogRepository,
                null, gatewayRegistry, objectMapper);
    }

    public PaymentWebhookService(OrderPersistencePort orderRepository,
                                 TransactionPersistencePort transactionRepository,
                                 OutboxPersistencePort outboxRepository,
                                 WebhookAuditPersistencePort webhookLogRepository,
                                 PaymentGatewayPort paymentGatewayPort,
                                 ObjectMapper objectMapper) {
        this(orderRepository, transactionRepository, outboxRepository, webhookLogRepository,
                new PaymentGatewayRegistry(List.of(paymentGatewayPort)), objectMapper);
    }

    @Transactional
    public void processVietQrWebhook(String rawPayload, String headersJson, String ipAddress) {
        processWebhook("VIETQR", rawPayload, headersJson, ipAddress);
    }

    @Transactional(noRollbackFor = {InvalidSignatureException.class, OrderNotFoundException.class, PaymentGatewayException.class})
    public void processWebhook(String provider, String rawPayload, String headersJson, String ipAddress) {
        String normalizedProvider = provider.trim().toUpperCase(java.util.Locale.ROOT);
        PaymentGatewayPort gateway = gatewayRegistry.get(normalizedProvider);
        PaymentWebhookNotification notification;
        try {
            notification = gateway.parseAndVerifyWebhook(rawPayload);
        } catch (InvalidSignatureException e) {
            recordAuditLog(normalizedProvider, headersJson, rawPayload, false, ipAddress);
            throw e;
        }
        recordAuditLog(normalizedProvider, headersJson, rawPayload, true, ipAddress);
        processNotification(normalizedProvider, notification, rawPayload);
    }

    private void recordAuditLog(String provider, String headersJson, String rawPayload,
                                boolean signatureValid, String ipAddress) {
        if (webhookAuditLogService != null) {
            webhookAuditLogService.recordAuditLog(provider, headersJson, rawPayload, signatureValid, ipAddress);
        } else if (webhookLogRepository != null) {
            webhookLogRepository.saveWebhookAudit(new WebhookLog(provider, headersJson, rawPayload, signatureValid, ipAddress));
        }
    }

    @Transactional
    public void processTrustedNotification(String provider, PaymentWebhookNotification notification, String rawPayload) {
        processNotification(provider, notification, rawPayload);
    }

    private void processNotification(String provider, PaymentWebhookNotification notification, String rawPayload) {
        Order order = orderRepository.findByOrderCodeWithLock(notification.orderCode())
                .orElseThrow(() -> new OrderNotFoundException(
                        "Không tìm thấy đơn hàng với orderCode: " + notification.orderCode()));

        if (!matchesProvider(provider, order.getPaymentProvider())) {
            throw new PaymentGatewayException("Webhook provider does not match the order payment provider");
        }
        if (notification.amount() != null && notification.amount().compareTo(order.getAmount()) != 0) {
            throw new PaymentGatewayException("Webhook amount does not match the order amount");
        }
        if (order.getStatus() == OrderStatus.PAID) {
            log.info("Order {} is already PAID. Duplicate webhook skipped idempotently.", order.getOrderCode());
            return;
        }

        String providerTxnId = notification.providerTransactionId() != null
                && !notification.providerTransactionId().isBlank()
                ? notification.providerTransactionId()
                : provider + "-REF-" + notification.orderCode() + "-" + System.currentTimeMillis();
        if (transactionRepository.findByProviderAndProviderTxnId(provider, providerTxnId).isPresent()) {
            log.info("Transaction {} already processed. Skipping duplicate.", providerTxnId);
            return;
        }

        if (notification.successful()) {
            handleSuccessfulPayment(order, provider, notification, providerTxnId, rawPayload);
        } else {
            handleFailedPayment(order, provider, notification, providerTxnId, rawPayload);
        }
    }

    private boolean matchesProvider(String webhookProvider, String orderProvider) {
        if (webhookProvider.equalsIgnoreCase(orderProvider)) {
            return true;
        }
        return VIETQR_ALIASES.contains(webhookProvider.toUpperCase(java.util.Locale.ROOT))
                && VIETQR_ALIASES.contains(orderProvider.toUpperCase(java.util.Locale.ROOT));
    }

    private void handleSuccessfulPayment(Order order, String provider, PaymentWebhookNotification notification,
                                         String providerTxnId, String rawPayload) {
        log.info("Marking order {} as PAID. Amount: {}", order.getOrderCode(), notification.amount());

        order.setStatus(OrderStatus.PAID);
        orderRepository.saveOrder(order);

        BigDecimal txnAmount = notification.amount() != null
                ? notification.amount()
                : order.getAmount();

        Transaction transaction = new Transaction(
                UUID.randomUUID(),
                order,
                provider,
                providerTxnId,
                notification.providerOrderId(),
                txnAmount,
                order.getCurrency(),
                TransactionStatus.SUCCESS,
                rawPayload
        );
        transactionRepository.saveTransaction(transaction);

        PaymentCompletedEvent event = PaymentCompletedEvent.of(
                order.getId(),
                order.getOrderCode(),
                order.getUserId(),
                order.getItemType().name(),
                order.getItemId(),
                order.getAmount(),
                order.getCurrency(),
                transaction.getId(),
                provider,
                providerTxnId,
                Instant.now()
        );

        saveOutboxEvent("Order", order.getId().toString(), "payment.completed", event);
        log.info("Transaction & Outbox event recorded for order {}", order.getOrderCode());
    }

    private void handleFailedPayment(Order order, String provider, PaymentWebhookNotification notification,
                                     String providerTxnId, String rawPayload) {
        log.warn("Payment failed for order {}", order.getOrderCode());

        order.setStatus(OrderStatus.FAILED);
        orderRepository.saveOrder(order);

        BigDecimal txnAmount = notification.amount() != null
                ? notification.amount()
                : order.getAmount();

        Transaction transaction = new Transaction(
                UUID.randomUUID(),
                order,
                provider,
                providerTxnId,
                notification.providerOrderId(),
                txnAmount,
                order.getCurrency(),
                TransactionStatus.FAILED,
                rawPayload
        );
        transactionRepository.saveTransaction(transaction);

        PaymentFailedEvent event = PaymentFailedEvent.of(
                order.getId(),
                order.getOrderCode(),
                order.getUserId(),
                order.getAmount(),
                order.getCurrency(),
                provider,
                "PAYMENT_FAILED",
                "Payment failed or rejected by provider"
        );
        saveOutboxEvent("Order", order.getId().toString(), "payment.failed", event);
        log.info("PaymentFailedEvent saved to Outbox for order {}", order.getOrderCode());
    }

    private void saveOutboxEvent(String aggregateType, String aggregateId,
                                String eventType, Object payloadObj) {
        try {
            String payloadJson = objectMapper.writeValueAsString(payloadObj);
            OutboxEvent outboxEvent = new OutboxEvent(aggregateType, aggregateId, eventType, payloadJson);
            outboxRepository.saveOutboxEvent(outboxEvent);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize outbox event: {}", eventType, e);
            throw new IllegalStateException("Failed to serialize outbox event payload", e);
        }
    }
}
