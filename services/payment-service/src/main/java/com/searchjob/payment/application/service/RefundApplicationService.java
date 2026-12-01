package com.searchjob.payment.application.service;

import com.searchjob.payment.application.port.in.CompleteManualRefundCommand;
import com.searchjob.payment.application.port.in.RefundOrderCommand;
import com.searchjob.payment.application.port.in.RefundUseCases;
import com.searchjob.payment.application.port.out.EventPayloadSerializerPort;
import com.searchjob.payment.application.port.out.OrderPersistencePort;
import com.searchjob.payment.application.port.out.OutboxPersistencePort;
import com.searchjob.payment.application.port.out.PaymentGatewayPort;
import com.searchjob.payment.application.port.out.PaymentGatewayResolverPort;
import com.searchjob.payment.application.port.out.RefundPersistencePort;
import com.searchjob.payment.application.port.out.TransactionPersistencePort;
import com.searchjob.payment.application.port.out.TransactionPort;
import com.searchjob.payment.domain.exception.OrderNotFoundException;
import com.searchjob.payment.domain.exception.PaymentException;
import com.searchjob.payment.domain.exception.PaymentGatewayException;
import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import com.searchjob.payment.domain.model.OutboxEvent;
import com.searchjob.payment.domain.model.PageQuery;
import com.searchjob.payment.domain.model.PagedResult;
import com.searchjob.payment.domain.model.Refund;
import com.searchjob.payment.domain.model.RefundCommand;
import com.searchjob.payment.domain.model.RefundResult;
import com.searchjob.payment.domain.model.RefundSource;
import com.searchjob.payment.domain.model.RefundStatus;
import com.searchjob.payment.domain.model.Transaction;
import com.searchjob.payment.domain.model.TransactionStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Pure application service orchestrating automated, manual, and Saga compensation refunds. */
public class RefundApplicationService implements RefundUseCases {

    private static final Logger log = LoggerFactory.getLogger(RefundApplicationService.class);

    private final OrderPersistencePort orderRepository;
    private final TransactionPersistencePort transactionRepository;
    private final RefundPersistencePort refundRepository;
    private final OutboxPersistencePort outboxRepository;
    private final PaymentGatewayResolverPort gatewayResolver;
    private final EventPayloadSerializerPort payloadSerializer;
    private final TransactionPort transactionPort;

    public RefundApplicationService(OrderPersistencePort orderRepository,
                                    TransactionPersistencePort transactionRepository,
                                    RefundPersistencePort refundRepository,
                                    OutboxPersistencePort outboxRepository,
                                    PaymentGatewayResolverPort gatewayResolver,
                                    EventPayloadSerializerPort payloadSerializer,
                                    TransactionPort transactionPort) {
        this.orderRepository = orderRepository;
        this.transactionRepository = transactionRepository;
        this.refundRepository = refundRepository;
        this.outboxRepository = outboxRepository;
        this.gatewayResolver = gatewayResolver;
        this.payloadSerializer = payloadSerializer;
        this.transactionPort = transactionPort != null ? transactionPort : TransactionPort.direct();
    }

    @Override
    public Refund refundOrderByAdmin(RefundOrderCommand command) {
        return transactionPort.inTransaction(() -> {
            Order order = orderRepository.findByIdWithLock(command.orderId())
                    .orElseThrow(() -> new OrderNotFoundException("Order with ID " + command.orderId() + " not found"));
            order.assertEligibleForAdminRefund();

            BigDecimal refundAmount = command.amount() != null ? command.amount() : order.getAmount();
            if (refundAmount.compareTo(order.getAmount()) != 0) {
                throw new PaymentException("REFUND_AMOUNT_MISMATCH",
                        "Hiện tại chỉ hỗ trợ hoàn toàn phần (" + order.getAmount() + " " + order.getCurrency() + ")");
            }

            return executeRefund(order, command.adminId(), RefundSource.ADMIN_API, command.reason(), false);
        });
    }

    @Override
    public Refund completeManualRefund(CompleteManualRefundCommand command) {
        return transactionPort.inTransaction(() -> {
            Order order = orderRepository.findByIdWithLock(command.orderId())
                    .orElseThrow(() -> new OrderNotFoundException("Order with ID " + command.orderId() + " not found"));
            order.assertEligibleForManualRefundCompletion();

            Refund refund = refundRepository.findLatestRefundByOrderId(command.orderId())
                    .filter(r -> r.getStatus() != RefundStatus.COMPLETED)
                    .orElseGet(() -> createManualRefundRecord(order, command.note()));

            refund.setInitiatedBy(command.adminId());
            refund.setProviderRefundId(command.providerRefundId().trim());
            refund.setStatus(RefundStatus.COMPLETED);
            if (command.note() != null && !command.note().isBlank()) {
                refund.setRawResponse(command.note().trim());
            }
            refund = refundRepository.saveRefund(refund);

            order.markRefunded();
            orderRepository.saveOrder(order);

            recordRefundTransaction(order, refund, refund.getRawResponse());
            saveRefundedOutbox(order, refund);

            log.info("Manual refund completed for orderCode={} by admin={}, providerRefundId={}",
                    order.getOrderCode(), command.adminId(), refund.getProviderRefundId());
            return refund;
        });
    }

    @Override
    public void compensateFailedSubscription(UUID orderId, Long orderCode, String reason) {
        transactionPort.inTransaction(() -> {
            Optional<Order> orderOpt = orderId != null
                    ? orderRepository.findByIdWithLock(orderId)
                    : (orderCode != null ? orderRepository.findByOrderCodeWithLock(orderCode) : Optional.empty());

            if (orderOpt.isEmpty()) {
                log.warn("Saga compensation ignored: order not found (orderId={}, orderCode={})", orderId, orderCode);
                return null;
            }

            Order order = orderOpt.get();
            if (order.getStatus() == OrderStatus.REFUNDED || order.getStatus() == OrderStatus.REFUND_PENDING) {
                log.info("Order {} already in status {}. Skipping duplicate Saga compensation.",
                        order.getOrderCode(), order.getStatus());
                return null;
            }
            if (refundRepository.existsRefundByOrderIdAndSource(order.getId(), RefundSource.SAGA_COMPENSATION)) {
                log.info("Saga compensation already processed for order {}. Skipping.", order.getOrderCode());
                return null;
            }
            if (order.getStatus() != OrderStatus.PAID) {
                log.warn("Saga compensation skipped: order {} is in status {} (expected PAID)",
                        order.getOrderCode(), order.getStatus());
                return null;
            }

            String normalizedReason = (reason != null && !reason.isBlank())
                    ? reason
                    : "Hoàn tiền tự động do lỗi kích hoạt gói dịch vụ sau thanh toán";
            executeRefund(order, null, RefundSource.SAGA_COMPENSATION, normalizedReason, true);
            return null;
        });
    }

    @Override
    public List<Refund> getOrderRefunds(UUID orderId) {
        return transactionPort.inTransaction(() -> {
            if (orderRepository.findOrderById(orderId).isEmpty()) {
                throw new OrderNotFoundException("Order with ID " + orderId + " not found");
            }
            return refundRepository.findRefundsByOrderId(orderId);
        });
    }

    @Override
    public PagedResult<Refund> getRefundsForAdmin(RefundStatus status, PageQuery pageQuery) {
        return transactionPort.inTransaction(() -> refundRepository.findAllRefunds(status, pageQuery));
    }

    private Refund executeRefund(Order order, UUID initiatorId, RefundSource source, String reason, boolean tolerateGatewayFailure) {
        Optional<Transaction> successTxnOpt = transactionRepository != null
                ? transactionRepository.findByOrderIdOrderByCreatedAtDesc(order.getId()).stream()
                        .filter(tx -> tx.getStatus() == TransactionStatus.SUCCESS)
                        .findFirst()
                : Optional.empty();

        String providerTxnId = successTxnOpt.map(Transaction::getProviderTxnId).orElse(null);
        PaymentGatewayPort gateway = gatewayResolver.get(order.getPaymentProvider());

        UUID refundId = UUID.randomUUID();
        RefundCommand gatewayCommand = new RefundCommand(
                order.getOrderCode(),
                providerTxnId,
                order.getProviderOrderId(),
                order.getAmount(),
                reason,
                "refund-" + order.getOrderCode() + "-" + refundId.toString().substring(0, 8)
        );

        RefundResult result;
        try {
            result = gateway.refundPayment(gatewayCommand);
        } catch (PaymentGatewayException ex) {
            if (!tolerateGatewayFailure) {
                throw ex;
            }
            return recordFailedCompensationRefund(order, successTxnOpt.orElse(null), refundId, initiatorId, source, reason, ex);
        }

        Refund refund = buildRefund(refundId, order, successTxnOpt.orElse(null), initiatorId, source, reason);
        refund.setProviderRefundId(result.providerRefundId());
        refund.setRawResponse(result.rawResponse());

        if (result.success()) {
            refund.setStatus(RefundStatus.COMPLETED);
            refund = refundRepository.saveRefund(refund);

            order.markRefunded();
            orderRepository.saveOrder(order);

            recordRefundTransaction(order, refund, result.rawResponse());
            saveRefundedOutbox(order, refund);

            log.info("Order {} refunded via {} (source={}, providerRefundId={})",
                    order.getOrderCode(), order.getPaymentProvider(), source, refund.getProviderRefundId());
            return refund;
        }

        RefundStatus pendingStatus = result.manualActionRequired() ? RefundStatus.MANUAL_REQUIRED : RefundStatus.PENDING;
        refund.setStatus(pendingStatus);
        refund = refundRepository.saveRefund(refund);

        order.markRefundPending();
        orderRepository.saveOrder(order);

        saveRefundRequestedOutbox(order, refund);
        log.info("Order {} marked REFUND_PENDING ({}) via {} (source={})",
                order.getOrderCode(), pendingStatus, order.getPaymentProvider(), source);
        return refund;
    }

    private Refund recordFailedCompensationRefund(Order order, Transaction sourceTxn, UUID refundId,
                                                  UUID initiatorId, RefundSource source, String reason,
                                                  PaymentGatewayException ex) {
        log.error("Gateway refund failed during Saga compensation for order {}: {}",
                order.getOrderCode(), ex.getMessage());
        Refund failedRefund = buildRefund(refundId, order, sourceTxn, initiatorId, source, reason);
        failedRefund.setStatus(RefundStatus.FAILED);
        failedRefund.setRawResponse(ex.getMessage());
        failedRefund = refundRepository.saveRefund(failedRefund);

        order.markRefundPending();
        orderRepository.saveOrder(order);

        saveRefundRequestedOutbox(order, failedRefund);
        return failedRefund;
    }

    private Refund createManualRefundRecord(Order order, String note) {
        Refund created = new Refund();
        created.setId(UUID.randomUUID());
        created.setOrderId(order.getId());
        created.setOrderCode(order.getOrderCode());
        created.setUserId(order.getUserId());
        created.setAmount(order.getAmount());
        created.setCurrency(order.getCurrency());
        created.setProvider(order.getPaymentProvider());
        created.setSource(RefundSource.ADMIN_API);
        created.setReason(note != null && !note.isBlank() ? note : "Manual refund confirmation");
        return created;
    }

    private Refund buildRefund(UUID refundId, Order order, Transaction sourceTxn, UUID initiatorId,
                               RefundSource source, String reason) {
        Refund refund = new Refund();
        refund.setId(refundId);
        refund.setOrderId(order.getId());
        refund.setOrderCode(order.getOrderCode());
        refund.setTransactionId(sourceTxn != null ? sourceTxn.getId() : null);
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
                order.getId(),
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

    private void saveRefundedOutbox(Order order, Refund refund) {
        if (outboxRepository == null || payloadSerializer == null) {
            return;
        }
        String payloadJson = payloadSerializer.serializePaymentRefunded(order, refund);
        outboxRepository.saveOutboxEvent(new OutboxEvent("Order", order.getId().toString(), "payment.refunded", payloadJson));
    }

    private void saveRefundRequestedOutbox(Order order, Refund refund) {
        if (outboxRepository == null || payloadSerializer == null) {
            return;
        }
        String payloadJson = payloadSerializer.serializePaymentRefundRequested(order, refund);
        outboxRepository.saveOutboxEvent(new OutboxEvent("Order", order.getId().toString(), "payment.refund_requested", payloadJson));
    }
}
