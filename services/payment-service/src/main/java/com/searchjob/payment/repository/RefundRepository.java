package com.searchjob.payment.repository;

import com.searchjob.payment.application.port.out.RefundPersistencePort;
import com.searchjob.payment.entity.Refund;
import com.searchjob.payment.entity.RefundSource;
import com.searchjob.payment.entity.RefundStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface RefundRepository extends JpaRepository<Refund, UUID>, RefundPersistencePort {

    List<Refund> findByOrderIdOrderByCreatedAtDesc(UUID orderId);

    Optional<Refund> findFirstByOrderIdOrderByCreatedAtDesc(UUID orderId);

    boolean existsByOrderIdAndSource(UUID orderId, RefundSource source);

    @Query("SELECT r FROM Refund r WHERE (:status IS NULL OR r.status = :status) ORDER BY r.createdAt DESC")
    Page<Refund> findAllByOptionalStatus(@Param("status") RefundStatus status, Pageable pageable);

    @Override
    default Refund saveRefund(Refund refund) {
        return save(refund);
    }

    @Override
    default Optional<Refund> findRefundById(UUID id) {
        return findById(id);
    }

    @Override
    default List<Refund> findRefundsByOrderId(UUID orderId) {
        return findByOrderIdOrderByCreatedAtDesc(orderId);
    }

    @Override
    default Optional<Refund> findLatestRefundByOrderId(UUID orderId) {
        return findFirstByOrderIdOrderByCreatedAtDesc(orderId);
    }

    @Override
    default boolean existsRefundByOrderIdAndSource(UUID orderId, RefundSource source) {
        return existsByOrderIdAndSource(orderId, source);
    }

    @Override
    default Page<Refund> findAllRefunds(RefundStatus status, Pageable pageable) {
        return findAllByOptionalStatus(status, pageable);
    }
}
