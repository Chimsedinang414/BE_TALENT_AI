package com.searchjob.payment.adapter.out.persistence.repository;

import com.searchjob.payment.adapter.out.persistence.entity.TransactionJpaEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Spring Data JPA repository for {@link TransactionJpaEntity}. */
@Repository
public interface TransactionJpaRepository extends JpaRepository<TransactionJpaEntity, UUID> {

    @EntityGraph(attributePaths = {"order"})
    Optional<TransactionJpaEntity> findByProviderAndProviderTxnId(String provider, String providerTxnId);

    @EntityGraph(attributePaths = {"order"})
    List<TransactionJpaEntity> findByOrderIdOrderByCreatedAtDesc(UUID orderId);
}
