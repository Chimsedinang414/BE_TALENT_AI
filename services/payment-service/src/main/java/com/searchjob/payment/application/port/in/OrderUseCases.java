package com.searchjob.payment.application.port.in;

import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import com.searchjob.payment.domain.model.PageQuery;
import com.searchjob.payment.domain.model.PagedResult;
import com.searchjob.payment.domain.model.PaymentStatistics;
import com.searchjob.payment.domain.model.Transaction;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Inbound port for order lifecycle, querying, and administrative statistics use cases. */
public interface OrderUseCases {

    Order createOrder(CreateOrderCommand command);

    Order getOrderById(UUID orderId, UUID currentUserId, boolean isAdmin);

    Order getOrderStatus(UUID orderId, UUID currentUserId, boolean isAdmin);

    default Optional<Order> findOrderByOrderCode(Long orderCode) {
        return Optional.empty();
    }

    Order cancelOrder(UUID orderId, UUID currentUserId, boolean isAdmin, String cancellationReason);

    PagedResult<Order> getMyOrders(UUID userId, OrderStatus status, PageQuery pageQuery);

    List<Order> getMyOrders(UUID userId);

    default PagedResult<Order> getAllOrdersForAdmin(OrderStatus status, UUID userId, String provider, PageQuery pageQuery) {
        return PagedResult.empty(pageQuery);
    }

    default PaymentStatistics getPaymentStatistics() {
        return new PaymentStatistics(java.math.BigDecimal.ZERO, 0L, 0L, 0L, 0L, 0L, 0L, 0L, Map.of());
    }

    default List<Transaction> getOrderTransactions(UUID orderId, UUID currentUserId, boolean isAdmin) {
        return List.of();
    }

    default int purgeExpiredIdempotencyKeys() {
        return 0;
    }
}
