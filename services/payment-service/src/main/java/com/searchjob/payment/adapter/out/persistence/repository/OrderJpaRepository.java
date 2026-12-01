package com.searchjob.payment.adapter.out.persistence.repository;

import com.searchjob.payment.adapter.out.persistence.entity.OrderJpaEntity;
import com.searchjob.payment.domain.model.OrderStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Spring Data JPA repository for {@link OrderJpaEntity}. */
@Repository
public interface OrderJpaRepository extends JpaRepository<OrderJpaEntity, UUID> {

    Optional<OrderJpaEntity> findByOrderCode(Long orderCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM OrderJpaEntity o WHERE o.orderCode = :orderCode")
    Optional<OrderJpaEntity> findByOrderCodeWithLock(@Param("orderCode") Long orderCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM OrderJpaEntity o WHERE o.id = :id")
    Optional<OrderJpaEntity> findByIdWithLock(@Param("id") UUID id);

    List<OrderJpaEntity> findByUserIdOrderByCreatedAtDesc(UUID userId);

    Page<OrderJpaEntity> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    Page<OrderJpaEntity> findByUserIdAndStatusOrderByCreatedAtDesc(UUID userId, OrderStatus status, Pageable pageable);

    @Query("SELECT o FROM OrderJpaEntity o WHERE o.status = :status AND o.expiresAt < :now ORDER BY o.expiresAt ASC")
    List<OrderJpaEntity> findExpiredOrders(@Param("status") OrderStatus status, @Param("now") Instant now, Pageable pageable);

    @Query("SELECT COUNT(o) FROM OrderJpaEntity o WHERE o.status = :status")
    long countOrdersByStatus(@Param("status") OrderStatus status);

    @Query("SELECT COALESCE(SUM(o.amount), 0) FROM OrderJpaEntity o WHERE o.status = :status")
    BigDecimal sumAmountByStatus(@Param("status") OrderStatus status);

    @Query("SELECT o.paymentProvider, COALESCE(SUM(o.amount), 0) FROM OrderJpaEntity o WHERE o.status = 'PAID' GROUP BY o.paymentProvider")
    List<Object[]> sumRevenueByProvider();

    @Query("SELECT o FROM OrderJpaEntity o WHERE " +
           "(:status IS NULL OR o.status = :status) AND " +
           "(:userId IS NULL OR o.userId = :userId) AND " +
           "(:paymentProvider IS NULL OR o.paymentProvider = :paymentProvider) " +
           "ORDER BY o.createdAt DESC")
    Page<OrderJpaEntity> findAdminOrdersQuery(
            @Param("status") OrderStatus status,
            @Param("userId") UUID userId,
            @Param("paymentProvider") String paymentProvider,
            Pageable pageable);
}
