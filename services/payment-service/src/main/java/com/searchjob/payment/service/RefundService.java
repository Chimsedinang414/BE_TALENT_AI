package com.searchjob.payment.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.application.port.in.RefundUseCases;
import com.searchjob.payment.application.port.out.OrderPersistencePort;
import com.searchjob.payment.application.port.out.OutboxPersistencePort;
import com.searchjob.payment.application.port.out.RefundPersistencePort;
import com.searchjob.payment.application.port.out.TransactionPersistencePort;
import com.searchjob.payment.dto.event.PaymentRefundRequestedEvent;
import com.searchjob.payment.dto.event.PaymentRefundedEvent;
import com.searchjob.payment.dto.request.CompleteManualRefundRequest;
import com.searchjob.payment.dto.request.RefundRequest;
import com.searchjob.payment.dto.response.RefundResponse;
import com.searchjob.payment.entity.Order;
import com.searchjob.payment.entity.OrderStatus;
import com.searchjob.payment.entity.OutboxEvent;
import com.searchjob.payment.entity.Refund;
import com.searchjob.payment.entity.RefundSource;
import com.searchjob.payment.entity.RefundStatus;
import com.searchjob.payment.entity.Transaction;
import com.searchjob.payment.entity.TransactionStatus;
import com.searchjob.payment.exception.InvalidOrderStateException;
import com.searchjob.payment.exception.OrderNotFoundException;
import com.searchjob.payment.exception.PaymentException;
import com.searchjob.payment.exception.PaymentGatewayException;
import com.searchjob.payment.gateway.PaymentGatewayPort;
import com.searchjob.payment.gateway.PaymentGatewayRegistry;
import com.searchjob.payment.gateway.RefundCommand;
import com.searchjob.payment.gateway.RefundResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class RefundService implements RefundUseCases {

    private static final Logger log = LoggerFactory.getLogger(RefundService.class);

    private final OrderPersistencePort orderRepository;
    private final TransactionPersistencePort transactionRepository;
    private final RefundPersistencePort refundRepository;
    private final OutboxPersistencePort outboxRepository;
    private final PaymentGatewayRegistry gatewayRegistry;
    private final ObjectMapper objectMapper;

    @Autowired
    public RefundService(OrderPersistencePort orderRepository,
                         TransactionPersistencePort transactionRepository,
                         RefundPersistencePort refundRepository,
                         OutboxPersistencePort outboxRepository,
                         PaymentGatewayRegistry gatewayRegistry,
                         ObjectMapper objectMapper) {
        this.orderRepository = orderRepository;
        this.transactionRepository = transactionRepository;
        this.refundRepository = refundRepository;
        this.outboxRepository = outboxRepository;
        this.gatewayRegistry = gatewayRegistry;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper().findAndRegisterModules();
    }

    @Override
    @Transactional
    public RefundResponse refundOrderByAdmin(UUID orderId, UUID adminId, RefundRequest request) {
        Order order = orderRepository.findByIdWithLock(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Order with ID " + orderId + " not found"));

        if (order.getStatus() == OrderStatus.REFUNDED) {
            throw new InvalidOrderStateException("Order " + order.getOrderCode() + " has already been refunded");
        }
        if (order.getStatus() != OrderStatus.PAID && order.getStatus() != OrderStatus.REFUND_PENDING) {
            throw new InvalidOrderStateException("Chỉ có thể hoàn tiền cho đơn hàng ở trạng thái PAID hoặc REFUND_PENDING. Trạng thái hiện tại: " + order.getStatus());
        }

        BigDecimal refundAmount = request.amount() != null ? request.amount() : order.getAmount();
        if (refundAmount.compareTo(order.getAmount()) != 0) {
            throw new PaymentException("REFUND_AMOUNT_MISMATCH",
                    "Hiện tại chỉ hỗ trợ hoàn toàn phần (" + order.getAmount() + " " + order.getCurrency() + ")");
        }

        Refund refund = executeRefund(order, adminId, RefundSource.ADMIN_API, request.reason(), false);
        return RefundResponse.from(refund);
    }

    @Override
    @Transactional
    public RefundResponse completeManualRefund(UUID orderId, UUID adminId, CompleteManualRefundRequest request) {
        Order order = orderRepository.findByIdWithLock(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Order with ID " + orderId + " not found"));

        if (order.getStatus() == OrderStatus.REFUNDED) {
            throw new InvalidOrderStateException("Order " + order.getOrderCode() + " has already been refunded");
        }
        if (order.getStatus() != OrderStatus.REFUND_PENDING) {
            throw new InvalidOrderStateException("Chỉ có thể xác nhận hoàn tiền thủ công cho đơn hàng ở trạng thái REFUND_PENDING. Trạng thái hiện tại: " + order.getStatus());
        }

        Refund refund = refundRepository.findLatestRefundByOrderId(orderId)
                .filter(r -> r.getStatus() != RefundStatus.COMPLETED)
                .orElseGet(() -> {
                    Refund created = new Refund();
                    created.setId(UUID.randomUUID());
                    created.setOrder(order);
                    created.setUserId(order.getUserId());
                    created.setAmount(order.getAmount());
                    created.setCurrency(order.getCurrency());
                    created.setProvider(order.getPaymentProvider());
                    created.setSource(RefundSource.ADMIN_API);
                    created.setReason(request.note() != null && !request.note().isBlank()
                            ? request.note()
                            : "Manual refund confirmation");
                    return created;
                });

        refund.setInitiatedBy(adminId);
        refund.setProviderRefundId(request.providerRefundId().trim());
        refund.setStatus(RefundStatus.COMPLETED);
        if (request.note() != null && !request.note().isBlank()) {
            refund.setRawResponse(request.note().trim());
        }
        refund = refundRepository.saveRefund(refund);

        order.setStatus(OrderStatus.REFUNDED);
        orderRepository.saveOrder(order);

        recordRefundTransaction(order, refund, refund.getRawResponse());
        saveOutboxEvent("Order", order.getId().toString(), "payment.refunded",
                PaymentRefundedEvent.of(
                        refund.getId(), order.getId(), order.getOrderCode(), order.getUserId(),
                        order.getItemType().name(), order.getItemId(), refund.getAmount(),
                        refund.getCurrency(), refund.getProvider(), refund.getProviderRefundId(),
                        refund.getReason(), refund.getSource().name(), Instant.now()
                ));

        log.info("Manual refund completed for orderCode={} by admin={}, providerRefundId={}",
                order.getOrderCode(), adminId, refund.getProviderRefundId());
        return RefundResponse.from(refund);
    }

    @Override
    @Transactional
    public void compensateFailedSubscription(UUID orderId, Long orderCode, String reason) {
        Optional<Order> orderOpt = orderId != null
                ? orderRepository.findByIdWithLock(orderId)
                : (orderCode != null ? orderRepository.findByOrderCodeWithLock(orderCode) : Optional.empty());

        if (orderOpt.isEmpty()) {
            log.warn("Saga compensation ignored: order not found (orderId={}, orderCode={})", orderId, orderCode);
            return;
        }

        Order order = orderOpt.get();
        if (order.getStatus() == OrderStatus.REFUNDED || order.getStatus() == OrderStatus.REFUND_PENDING) {
            log.info("Order {} already in status {}. Skipping duplicate Saga compensation.",
                    order.getOrderCode(), order.getStatus());
            return;
        }
        if (refundRepository.existsRefundByOrderIdAndSource(order.getId(), RefundSource.SAGA_COMPENSATION)) {
            log.info("Saga compensation already processed for order {}. Skipping.", order.getOrderCode());
            return;
        }
        if (order.getStatus() != OrderStatus.PAID) {
            log.warn("Saga compensation skipped: order {} is in status {} (expected PAID)",
                    order.getOrderCode(), order.getStatus());
            return;
        }

        String normalizedReason = reason != null && !reason.isBlank()
                ? reason
                : "Hoàn tiền tự động do lỗi kích hoạt gói dịch vụ sau thanh toán";
        executeRefund(order, null, RefundSource.SAGA_COMPENSATION, normalizedReason, true);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RefundResponse> getOrderRefunds(UUID orderId) {
        if (orderRepository.findOrderById(orderId).isEmpty()) {
            throw new OrderNotFoundException("Order with ID " + orderId + " not found");
        }
        return refundRepository.findRefundsByOrderId(orderId).stream()
                .map(RefundResponse::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<RefundResponse> getRefundsForAdmin(RefundStatus status, Pageable pageable) {
        return refundRepository.findAllRefunds(status, pageable).map(RefundResponse::from);
    }

    private Refund executeRefund(Order order, UUID initiatorId, RefundSource source, String reason, boolean tolerateGatewayFailure) {
        Optional<Transaction> successTxnOpt = transactionRepository != null
                ? transactionRepository.findByOrderIdOrderByCreatedAtDesc(order.getId()).stream()
                        .filter(tx -> tx.getStatus() == TransactionStatus.SUCCESS)
                        .findFirst()
                : Optional.empty();

        String providerTxnId = successTxnOpt.map(Transaction::getProviderTxnId).orElse(null);
        PaymentGatewayPort gateway = gatewayRegistry.get(order.getPaymentProvider());

        UUID refundId = UUID.randomUUID();
        RefundCommand command = new RefundCommand(
                order.getOrderCode(),
                providerTxnId,
                order.getProviderOrderId(),
                order.getAmount(),
                reason,
                "refund-" + order.getOrderCode() + "-" + refundId.toString().substring(0, 8)
        );

        RefundResult result;
        try {
            result = gateway.refundPayment(command);
        } catch (PaymentGatewayException ex) {
            if (!tolerateGatewayFailure) {
                throw ex;
            }
            log.error("Gateway refund failed during Saga compensation for order {}: {}",
                    order.getOrderCode(), ex.getMessage());
            Refund failedRefund = buildRefund(refundId, order, successTxnOpt.orElse(null), initiatorId, source, reason);
            failedRefund.setStatus(RefundStatus.FAILED);
            failedRefund.setRawResponse(ex.getMessage());
            failedRefund = refundRepository.saveRefund(failedRefund);

            order.setStatus(OrderStatus.REFUND_PENDING);
            orderRepository.saveOrder(order);

            saveOutboxEvent("Order", order.getId().toString(), "payment.refund_requested",
                    PaymentRefundRequestedEvent.of(
                            failedRefund.getId(), order.getId(), order.getOrderCode(), order.getUserId(),
                            order.getItemType().name(), order.getItemId(), failedRefund.getAmount(),
                            failedRefund.getCurrency(), failedRefund.getProvider(),
                            failedRefund.getStatus().name(), reason, source.name()
                    ));
            return failedRefund;
        }

        Refund refund = buildRefund(refundId, order, successTxnOpt.orElse(null), initiatorId, source, reason);
        refund.setProviderRefundId(result.providerRefundId());
        refund.setRawResponse(result.rawResponse());

        if (result.success()) {
            refund.setStatus(RefundStatus.COMPLETED);
            refund = refundRepository.saveRefund(refund);

            order.setStatus(OrderStatus.REFUNDED);
            orderRepository.saveOrder(order);

            recordRefundTransaction(order, refund, result.rawResponse());
            saveOutboxEvent("Order", order.getId().toString(), "payment.refunded",
                    PaymentRefundedEvent.of(
                            refund.getId(), order.getId(), order.getOrderCode(), order.getUserId(),
                            order.getItemType().name(), order.getItemId(), refund.getAmount(),
                            refund.getCurrency(), refund.getProvider(), refund.getProviderRefundId(),
                            refund.getReason(), source.name(), Instant.now()
                    ));
            log.info("Order {} refunded via {} (source={}, providerRefundId={})",
                    order.getOrderCode(), order.getPaymentProvider(), source, refund.getProviderRefundId());
            return refund;
        }

        RefundStatus pendingStatus = result.manualActionRequired() ? RefundStatus.MANUAL_REQUIRED : RefundStatus.PENDING;
        refund.setStatus(pendingStatus);
        refund = refundRepository.saveRefund(refund);

        order.setStatus(OrderStatus.REFUND_PENDING);
        orderRepository.saveOrder(order);

        saveOutboxEvent("Order", order.getId().toString(), "payment.refund_requested",
                PaymentRefundRequestedEvent.of(
                        refund.getId(), order.getId(), order.getOrderCode(), order.getUserId(),
                        order.getItemType().name(), order.getItemId(), refund.getAmount(),
                        refund.getCurrency(), refund.getProvider(),
                        pendingStatus.name(), reason, source.name()
                ));
        log.info("Order {} marked REFUND_PENDING ({}) via {} (source={})",
                order.getOrderCode(), pendingStatus, order.getPaymentProvider(), source);
        return refund;
    }

    private Refund buildRefund(UUID refundId, Order order, Transaction sourceTxn, UUID initiatorId,
                               RefundSource source, String reason) {
        Refund refund = new Refund();
        refund.setId(refundId);
        refund.setOrder(order);
        refund.setTransaction(sourceTxn);
        refund.setUserId(order.getUserId());
        refund.setInitiatedBy(initiatorId);
        refund.setAmount(order.getAmount());
        refund.setCurrency(order.getCurrency());
        refund.setProvider(order.getPaymentProvider());
        refund.setSource(source);
        refund.setReason(reason);
        return refund;
    }

    private void recordRefundTransaction(Order order, Refund refund, String rawResponse) {
        if (transactionRepository == null) {
            return;
        }
        Transaction refundTxn = new Transaction(
                UUID.randomUUID(),
                order,
                refund.getProvider(),
                "REFUND-" + refund.getId(),
                order.getProviderOrderId(),
                refund.getAmount(),
                refund.getCurrency(),
                TransactionStatus.REFUNDED,
                rawResponse
        );
        transactionRepository.saveTransaction(refundTxn);
    }

    private void saveOutboxEvent(String aggregateType, String aggregateId, String eventType, Object payloadObj) {
        if (outboxRepository == null) {
            return;
        }
        try {
            String payloadJson = objectMapper.writeValueAsString(payloadObj);
            outboxRepository.saveOutboxEvent(new OutboxEvent(aggregateType, aggregateId, eventType, payloadJson));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize refund outbox event payload", e);
        }
    }
}
