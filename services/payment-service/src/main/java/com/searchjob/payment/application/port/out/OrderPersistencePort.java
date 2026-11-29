package com.searchjob.payment.application.port.out;

import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import com.searchjob.payment.domain.model.PageQuery;
import com.searchjob.payment.domain.model.PagedResult;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Outbound persistence port for payment orders. */
public interface OrderPersistencePort {

    Optional<Order> findByOrderCode(Long orderCode);

    Optional<Order> findByOrderCodeWithLock(Long orderCode);

    Optional<Order> findByIdWithLock(UUID id);

    Optional<Order> findOrderById(UUID id);

    Order saveOrder(Order order);

    List<Order> findByUserIdOrderByCreatedAtDesc(UUID userId);

    PagedResult<Order> findByUserIdOrderByCreatedAtDesc(UUID userId, PageQuery pageQuery);

    PagedResult<Order> findByUserIdAndStatusOrderByCreatedAtDesc(UUID userId, OrderStatus status, PageQuery pageQuery);

    List<Order> findExpiredOrders(OrderStatus status, Instant now);

    PagedResult<Order> findAllOrders(OrderStatus status, UUID userId, String paymentProvider, PageQuery pageQuery);

    long countOrders();

    long countOrdersByStatus(OrderStatus status);

    BigDecimal sumAmountByStatus(OrderStatus status);

    Map<String, BigDecimal> sumRevenueByProvider();
}
