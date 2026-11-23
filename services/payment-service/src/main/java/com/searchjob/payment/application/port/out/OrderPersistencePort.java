package com.searchjob.payment.application.port.out;

import com.searchjob.payment.entity.Order;
import com.searchjob.payment.entity.OrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistence operations required by payment use cases. */
public interface OrderPersistencePort {
    Optional<Order> findByOrderCode(Long orderCode);
    Optional<Order> findByOrderCodeWithLock(Long orderCode);
    Optional<Order> findByIdWithLock(UUID id);
    Optional<Order> findOrderById(UUID id);
    Order saveOrder(Order order);
    List<Order> findByUserIdOrderByCreatedAtDesc(UUID userId);
    Page<Order> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);
    Page<Order> findByUserIdAndStatusOrderByCreatedAtDesc(UUID userId, OrderStatus status, Pageable pageable);
    List<Order> findExpiredOrders(OrderStatus status, Instant now);

    Page<Order> findAllOrders(OrderStatus status, UUID userId, String paymentProvider, Pageable pageable);
    long countOrders();
    long countOrdersByStatus(OrderStatus status);
    java.math.BigDecimal sumAmountByStatus(OrderStatus status);
    List<Object[]> sumRevenueByProvider();
}
