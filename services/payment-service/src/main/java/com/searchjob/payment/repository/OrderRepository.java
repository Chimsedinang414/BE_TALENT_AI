package com.searchjob.payment.repository;

import com.searchjob.payment.entity.Order;
import com.searchjob.payment.entity.OrderStatus;
import com.searchjob.payment.application.port.out.OrderPersistencePort;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface OrderRepository extends JpaRepository<Order, UUID>, OrderPersistencePort {

    @Override
    default Optional<Order> findOrderById(UUID id) { return findById(id); }

    @Override
    default Order saveOrder(Order order) { return save(order); }

    Optional<Order> findByOrderCode(Long orderCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.orderCode = :orderCode")
    Optional<Order> findByOrderCodeWithLock(@Param("orderCode") Long orderCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.id = :id")
    Optional<Order> findByIdWithLock(@Param("id") UUID id);

    List<Order> findByUserIdOrderByCreatedAtDesc(UUID userId);

    Page<Order> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    Page<Order> findByUserIdAndStatusOrderByCreatedAtDesc(UUID userId, OrderStatus status, Pageable pageable);

    @Query("SELECT o FROM Order o WHERE o.status = :status AND o.expiresAt < :now")
    List<Order> findExpiredOrders(@Param("status") OrderStatus status, @Param("now") Instant now);

    @Query("SELECT COUNT(o) FROM Order o WHERE o.status = :status")
    long countOrdersByStatus(@Param("status") OrderStatus status);

    @Query("SELECT COALESCE(SUM(o.amount), 0) FROM Order o WHERE o.status = :status")
    BigDecimal sumAmountByStatus(@Param("status") OrderStatus status);

    @Query("SELECT o.paymentProvider, COALESCE(SUM(o.amount), 0) FROM Order o WHERE o.status = 'PAID' GROUP BY o.paymentProvider")
    List<Object[]> sumRevenueByProvider();

    @Query("SELECT o FROM Order o WHERE " +
           "(:status IS NULL OR o.status = :status) AND " +
           "(:userId IS NULL OR o.userId = :userId) AND " +
           "(:paymentProvider IS NULL OR o.paymentProvider = :paymentProvider) " +
           "ORDER BY o.createdAt DESC")
    Page<Order> findAdminOrdersQuery(
            @Param("status") OrderStatus status,
            @Param("userId") UUID userId,
            @Param("paymentProvider") String paymentProvider,
            Pageable pageable);

    @Override
    default Page<Order> findAllOrders(OrderStatus status, UUID userId, String paymentProvider, Pageable pageable) {
        return findAdminOrdersQuery(status, userId, paymentProvider, pageable);
    }

    @Override
    default long countOrders() {
        return count();
    }
}

