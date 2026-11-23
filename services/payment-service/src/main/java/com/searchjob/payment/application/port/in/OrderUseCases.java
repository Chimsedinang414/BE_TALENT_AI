package com.searchjob.payment.application.port.in;

import com.searchjob.payment.dto.request.CreateOrderRequest;
import com.searchjob.payment.dto.response.OrderResponse;
import com.searchjob.payment.dto.response.OrderStatusResponse;
import com.searchjob.payment.dto.response.PaymentStatisticsResponse;
import com.searchjob.payment.dto.response.TransactionResponse;
import com.searchjob.payment.entity.OrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

/** Inbound port for order operations. Web controllers depend on this contract, not its implementation. */
public interface OrderUseCases {
    OrderResponse createOrder(UUID userId, CreateOrderRequest request);
    OrderResponse createOrder(UUID userId, CreateOrderRequest request, String idempotencyKey);
    OrderResponse getOrderById(UUID orderId, UUID currentUserId, boolean isAdmin);
    OrderStatusResponse getOrderStatus(UUID orderId, UUID currentUserId, boolean isAdmin);
    OrderResponse cancelOrder(UUID orderId, UUID currentUserId, boolean isAdmin, String cancellationReason);
    Page<OrderResponse> getMyOrders(UUID userId, OrderStatus status, Pageable pageable);
    List<OrderResponse> getMyOrders(UUID userId);

    default Page<OrderResponse> getAllOrdersForAdmin(OrderStatus status, UUID userId, String provider, Pageable pageable) {
        return Page.empty(pageable);
    }
    default PaymentStatisticsResponse getPaymentStatistics() {
        return new PaymentStatisticsResponse(java.math.BigDecimal.ZERO, 0L, 0L, 0L, 0L, 0L, java.util.Map.of());
    }
    default List<TransactionResponse> getOrderTransactions(UUID orderId, UUID currentUserId, boolean isAdmin) {
        return List.of();
    }
}
