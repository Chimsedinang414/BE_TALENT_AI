package com.searchjob.payment.adapter.out.persistence.repository;

import com.searchjob.payment.adapter.out.persistence.entity.RefundJpaEntity;
import com.searchjob.payment.domain.model.RefundSource;
import com.searchjob.payment.domain.model.RefundStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Spring Data JPA repository for {@link RefundJpaEntity}. */
@Repository
public interface RefundJpaRepository extends JpaRepository<RefundJpaEntity, UUID> {

    @EntityGraph(attributePaths = {"order", "transaction"})
    List<RefundJpaEntity> findByOrderIdOrderByCreatedAtDesc(UUID orderId);

    @EntityGraph(attributePaths = {"order", "transaction"})
    Optional<RefundJpaEntity> findFirstByOrderIdOrderByCreatedAtDesc(UUID orderId);

    boolean existsByOrderIdAndSource(UUID orderId, RefundSource source);

    @EntityGraph(attributePaths = {"order", "transaction"})
    @Query("SELECT r FROM RefundJpaEntity r WHERE (:status IS NULL OR r.status = :status) ORDER BY r.createdAt DESC")
    Page<RefundJpaEntity> findAllByOptionalStatus(@Param("status") RefundStatus status, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"order", "transaction"})
    Optional<RefundJpaEntity> findById(UUID id);
}
