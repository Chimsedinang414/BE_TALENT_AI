package com.searchjob.payment.adapter.out.persistence.mapper;

import com.searchjob.payment.adapter.out.persistence.entity.IdempotencyKeyJpaEntity;
import com.searchjob.payment.adapter.out.persistence.entity.OrderJpaEntity;
import com.searchjob.payment.adapter.out.persistence.entity.OutboxEventJpaEntity;
import com.searchjob.payment.adapter.out.persistence.entity.RefundJpaEntity;
import com.searchjob.payment.adapter.out.persistence.entity.TransactionJpaEntity;
import com.searchjob.payment.adapter.out.persistence.entity.WebhookLogJpaEntity;
import com.searchjob.payment.domain.model.IdempotencyRecord;
import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OutboxEvent;
import com.searchjob.payment.domain.model.PagedResult;
import com.searchjob.payment.domain.model.Refund;
import com.searchjob.payment.domain.model.Transaction;
import com.searchjob.payment.domain.model.WebhookAuditLog;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.function.Function;

/** Bidirectional mapper isolating pure domain models from JPA persistence entities. */
@Component
public class PaymentPersistenceMapper {

    public Order toDomain(OrderJpaEntity entity) {
        if (entity == null) {
            return null;
        }
        Order order = new Order(
                entity.getId(),
                entity.getOrderCode(),
                entity.getUserId(),
                entity.getItemType(),
                entity.getItemId(),
                entity.getAmount(),
                entity.getCurrency(),
                entity.getDescription(),
                entity.getStatus(),
                entity.getPaymentUrl(),
                entity.getQrCodeUrl(),
                entity.getExpiresAt()
        );
        order.setPaymentProvider(entity.getPaymentProvider());
        order.setProviderOrderId(entity.getProviderOrderId());
        order.setAppToAppToken(entity.getProviderAppToken());
        order.setUserEmail(entity.getUserEmail());
        order.setCompanyId(entity.getCompanyId());
        order.setPlanSnapshot(entity.getPlanSnapshot());
        order.setCreatedAt(entity.getCreatedAt());
        order.setUpdatedAt(entity.getUpdatedAt());
        return order;
    }

    public OrderJpaEntity toEntity(Order domain) {
        if (domain == null) {
            return null;
        }
        OrderJpaEntity entity = new OrderJpaEntity();
        entity.setId(domain.getId());
        entity.setOrderCode(domain.getOrderCode());
        entity.setUserId(domain.getUserId());
        entity.setUserEmail(domain.getUserEmail());
        entity.setCompanyId(domain.getCompanyId());
        entity.setPlanSnapshot(domain.getPlanSnapshot());
        entity.setItemType(domain.getItemType());
        entity.setItemId(domain.getItemId());
        entity.setPaymentProvider(domain.getPaymentProvider());
        entity.setProviderOrderId(domain.getProviderOrderId());
        entity.setProviderAppToken(domain.getAppToAppToken());
        entity.setAmount(domain.getAmount());
        entity.setCurrency(domain.getCurrency());
        entity.setDescription(domain.getDescription());
        entity.setStatus(domain.getStatus());
        entity.setPaymentUrl(domain.getPaymentUrl());
        entity.setQrCodeUrl(domain.getQrCodeUrl());
        entity.setExpiresAt(domain.getExpiresAt());
        entity.setCreatedAt(domain.getCreatedAt());
        entity.setUpdatedAt(domain.getUpdatedAt());
        return entity;
    }

    public Transaction toDomain(TransactionJpaEntity entity) {
        if (entity == null) {
            return null;
        }
        UUID orderId = entity.getOrder() != null ? entity.getOrder().getId() : null;
        Transaction transaction = new Transaction(
                entity.getId(),
                orderId,
                entity.getProvider(),
                entity.getProviderTxnId(),
                entity.getProviderOrderId(),
                entity.getAmount(),
                entity.getCurrency(),
                entity.getStatus(),
                entity.getRawResponse()
        );
        transaction.setCreatedAt(entity.getCreatedAt());
        return transaction;
    }

    public TransactionJpaEntity toEntity(Transaction domain, OrderJpaEntity orderRef) {
        if (domain == null) {
            return null;
        }
        TransactionJpaEntity entity = new TransactionJpaEntity();
        entity.setId(domain.getId());
        entity.setOrder(orderRef);
        entity.setProvider(domain.getProvider());
        entity.setProviderTxnId(domain.getProviderTxnId());
        entity.setProviderOrderId(domain.getProviderOrderId());
        entity.setAmount(domain.getAmount());
        entity.setCurrency(domain.getCurrency());
        entity.setStatus(domain.getStatus());
        entity.setRawResponse(domain.getRawResponse());
        entity.setCreatedAt(domain.getCreatedAt());
        return entity;
    }

    public Refund toDomain(RefundJpaEntity entity) {
        if (entity == null) {
            return null;
        }
        Refund refund = new Refund();
        refund.setId(entity.getId());
        if (entity.getOrder() != null) {
            refund.setOrderId(entity.getOrder().getId());
            refund.setOrderCode(entity.getOrder().getOrderCode());
        }
        if (entity.getTransaction() != null) {
            refund.setTransactionId(entity.getTransaction().getId());
        }
        refund.setUserId(entity.getUserId());
        refund.setInitiatedBy(entity.getInitiatedBy());
        refund.setAmount(entity.getAmount());
        refund.setCurrency(entity.getCurrency());
        refund.setProvider(entity.getProvider());
        refund.setProviderRefundId(entity.getProviderRefundId());
        refund.setReason(entity.getReason());
        refund.setSource(entity.getSource());
        refund.setStatus(entity.getStatus());
        refund.setRawResponse(entity.getRawResponse());
        refund.setCreatedAt(entity.getCreatedAt());
        refund.setUpdatedAt(entity.getUpdatedAt());
        return refund;
    }

    public RefundJpaEntity toEntity(Refund domain, OrderJpaEntity orderRef, TransactionJpaEntity transactionRef) {
        if (domain == null) {
            return null;
        }
        RefundJpaEntity entity = new RefundJpaEntity();
        entity.setId(domain.getId());
        entity.setOrder(orderRef);
        entity.setTransaction(transactionRef);
        entity.setUserId(domain.getUserId());
        entity.setInitiatedBy(domain.getInitiatedBy());
        entity.setAmount(domain.getAmount());
        entity.setCurrency(domain.getCurrency());
        entity.setProvider(domain.getProvider());
        entity.setProviderRefundId(domain.getProviderRefundId());
        entity.setReason(domain.getReason());
        entity.setSource(domain.getSource());
        entity.setStatus(domain.getStatus());
        entity.setRawResponse(domain.getRawResponse());
        entity.setCreatedAt(domain.getCreatedAt());
        entity.setUpdatedAt(domain.getUpdatedAt());
        return entity;
    }

    public OutboxEvent toDomain(OutboxEventJpaEntity entity) {
        if (entity == null) {
            return null;
        }
        OutboxEvent event = new OutboxEvent(
                entity.getAggregateType(),
                entity.getAggregateId(),
                entity.getEventType(),
                entity.getPayload()
        );
        event.setId(entity.getId());
        event.setCreatedAt(entity.getCreatedAt());
        event.setPublishedAt(entity.getPublishedAt());
        event.setRetryCount(entity.getRetryCount());
        event.setDeadLetteredAt(entity.getDeadLetteredAt());
        event.setLastError(entity.getLastError());
        return event;
    }

    public OutboxEventJpaEntity toEntity(OutboxEvent domain) {
        if (domain == null) {
            return null;
        }
        OutboxEventJpaEntity entity = new OutboxEventJpaEntity();
        entity.setId(domain.getId());
        entity.setAggregateType(domain.getAggregateType());
        entity.setAggregateId(domain.getAggregateId());
        entity.setEventType(domain.getEventType());
        entity.setPayload(domain.getPayload());
        entity.setCreatedAt(domain.getCreatedAt());
        entity.setPublishedAt(domain.getPublishedAt());
        entity.setRetryCount(domain.getRetryCount());
        entity.setDeadLetteredAt(domain.getDeadLetteredAt());
        entity.setLastError(domain.getLastError());
        return entity;
    }

    public IdempotencyRecord toDomain(IdempotencyKeyJpaEntity entity) {
        if (entity == null) {
            return null;
        }
        IdempotencyRecord record = new IdempotencyRecord(
                entity.getKey(),
                entity.getRequestHash(),
                entity.getResponseStatus(),
                entity.getResponseBody(),
                entity.getExpiresAt()
        );
        record.setCreatedAt(entity.getCreatedAt());
        return record;
    }

    public IdempotencyKeyJpaEntity toEntity(IdempotencyRecord domain) {
        if (domain == null) {
            return null;
        }
        IdempotencyKeyJpaEntity entity = new IdempotencyKeyJpaEntity();
        entity.setKey(domain.getKey());
        entity.setRequestHash(domain.getRequestHash());
        entity.setResponseStatus(domain.getResponseStatus());
        entity.setResponseBody(domain.getResponseBody());
        entity.setCreatedAt(domain.getCreatedAt());
        entity.setExpiresAt(domain.getExpiresAt());
        return entity;
    }

    public WebhookAuditLog toDomain(WebhookLogJpaEntity entity) {
        if (entity == null) {
            return null;
        }
        WebhookAuditLog log = new WebhookAuditLog(
                entity.getProvider(),
                entity.getHeaders(),
                entity.getPayload(),
                entity.isSignatureValid(),
                entity.getIpAddress()
        );
        log.setId(entity.getId());
        log.setReceivedAt(entity.getReceivedAt());
        return log;
    }

    public WebhookLogJpaEntity toEntity(WebhookAuditLog domain) {
        if (domain == null) {
            return null;
        }
        WebhookLogJpaEntity entity = new WebhookLogJpaEntity();
        entity.setId(domain.getId());
        entity.setProvider(domain.getProvider());
        entity.setHeaders(domain.getHeaders());
        entity.setPayload(domain.getPayload());
        entity.setSignatureValid(domain.isSignatureValid());
        entity.setIpAddress(domain.getIpAddress());
        entity.setReceivedAt(domain.getReceivedAt());
        return entity;
    }

    public <E, D> PagedResult<D> toPagedResult(Page<E> page, Function<E, D> elementMapper) {
        return new PagedResult<>(
                page.getContent().stream().map(elementMapper).toList(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages()
        );
    }
}
