package com.searchjob.payment.adapter.in.web.mapper;

import com.searchjob.payment.adapter.in.web.dto.request.CompleteManualRefundRequest;
import com.searchjob.payment.adapter.in.web.dto.request.CreateOrderRequest;
import com.searchjob.payment.adapter.in.web.dto.request.RefundRequest;
import com.searchjob.payment.adapter.in.web.dto.response.OrderResponse;
import com.searchjob.payment.adapter.in.web.dto.response.OrderStatusResponse;
import com.searchjob.payment.adapter.in.web.dto.response.PaymentStatisticsResponse;
import com.searchjob.payment.adapter.in.web.dto.response.RefundResponse;
import com.searchjob.payment.adapter.in.web.dto.response.TransactionResponse;
import com.searchjob.payment.application.port.in.CompleteManualRefundCommand;
import com.searchjob.payment.application.port.in.CreateOrderCommand;
import com.searchjob.payment.application.port.in.RefundOrderCommand;
import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.PageQuery;
import com.searchjob.payment.domain.model.PagedResult;
import com.searchjob.payment.domain.model.PaymentStatistics;
import com.searchjob.payment.domain.model.Refund;
import com.searchjob.payment.domain.model.Transaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/** Maps HTTP DTOs and Spring Data pagination types to pure application commands and domain models. */
@Component
public class PaymentWebMapper {

    public CreateOrderCommand toCommand(UUID userId, CreateOrderRequest request, String idempotencyKey) {
        return toCommand(userId, null, request, idempotencyKey);
    }

    public CreateOrderCommand toCommand(UUID userId, String userEmail, CreateOrderRequest request, String idempotencyKey) {
        return new CreateOrderCommand(
                userId,
                userEmail,
                request.itemType(),
                request.itemId(),
                request.amount(),
                request.description(),
                request.paymentMethod(),
                request.returnUrl(),
                request.cancelUrl(),
                idempotencyKey
        );
    }

    public CreateOrderCommand toMobileCommand(
            UUID userId, String userEmail, CreateOrderRequest request, String idempotencyKey) {
        return new CreateOrderCommand(
                userId,
                userEmail,
                request.itemType(),
                request.itemId(),
                request.amount(),
                request.description(),
                request.paymentMethod(),
                request.returnUrl(),
                request.cancelUrl(),
                idempotencyKey,
                true
        );
    }

    public RefundOrderCommand toCommand(UUID orderId, UUID adminId, RefundRequest request) {
        return new RefundOrderCommand(orderId, adminId, request.amount(), request.reason());
    }

    public CompleteManualRefundCommand toCommand(UUID orderId, UUID adminId, CompleteManualRefundRequest request) {
        return new CompleteManualRefundCommand(orderId, adminId, request.providerRefundId(), request.note());
    }

    public PageQuery toPageQuery(Pageable pageable) {
        if (pageable == null || pageable.isUnpaged()) {
            return PageQuery.of(0, 20);
        }
        return PageQuery.of(pageable.getPageNumber(), pageable.getPageSize());
    }

    public OrderResponse toOrderResponse(Order order) {
        return OrderResponse.from(order);
    }

    public OrderStatusResponse toOrderStatusResponse(Order order) {
        return OrderStatusResponse.from(order);
    }

    public RefundResponse toRefundResponse(Refund refund) {
        return RefundResponse.from(refund);
    }

    public TransactionResponse toTransactionResponse(Transaction transaction) {
        return TransactionResponse.from(transaction);
    }

    public PaymentStatisticsResponse toStatisticsResponse(PaymentStatistics stats) {
        return PaymentStatisticsResponse.from(stats);
    }

    public <D, R> Page<R> toSpringPage(PagedResult<D> pagedResult, Pageable requestedPageable, Function<D, R> mapper) {
        List<R> mapped = pagedResult.content().stream().map(mapper).toList();
        Pageable effectivePageable = (requestedPageable != null && requestedPageable.isPaged())
                ? requestedPageable
                : PageRequest.of(pagedResult.page(), Math.max(1, pagedResult.size()));
        return new PageImpl<>(mapped, effectivePageable, pagedResult.totalElements());
    }
}
