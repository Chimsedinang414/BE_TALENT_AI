package com.searchjob.subscription.adapter.out.persistence.repository;

import com.searchjob.subscription.adapter.out.persistence.entity.Subscription;
import com.searchjob.subscription.adapter.out.persistence.entity.SubscriptionStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SubscriptionRepository extends JpaRepository<Subscription, UUID> {

    @EntityGraph(attributePaths = {"plan", "plan.features"})
    @Query("SELECT s FROM Subscription s " +
           "WHERE s.userId = :userId AND s.status = 'ACTIVE' AND s.expiresAt > :now " +
           "ORDER BY s.expiresAt DESC")
    List<Subscription> findActiveSubscriptionsByUserId(@Param("userId") UUID userId, @Param("now") Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Subscription s " +
           "WHERE s.userId = :userId AND s.status = 'ACTIVE' AND s.expiresAt > :now " +
           "ORDER BY s.expiresAt DESC")
    List<Subscription> findActiveSubscriptionsByUserIdWithLock(@Param("userId") UUID userId, @Param("now") Instant now);

    default Optional<Subscription> findCurrentActiveByUserId(UUID userId, Instant now) {
        List<Subscription> activeList = findActiveSubscriptionsByUserId(userId, now);
        return activeList.isEmpty() ? Optional.empty() : Optional.of(activeList.get(0));
    }

    default Optional<Subscription> findCurrentActiveByUserIdWithLock(UUID userId, Instant now) {
        List<Subscription> activeList = findActiveSubscriptionsByUserIdWithLock(userId, now);
        return activeList.isEmpty() ? Optional.empty() : Optional.of(activeList.get(0));
    }

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Subscription s WHERE s.id = :id")
    Optional<Subscription> findByIdWithLock(@Param("id") UUID id);

    @EntityGraph(attributePaths = {"plan", "plan.features"})
    Optional<Subscription> findByOrderId(UUID orderId);

    @Override
    @EntityGraph(attributePaths = {"plan", "plan.features"})
    Optional<Subscription> findById(UUID id);

    List<Subscription> findByUserIdOrderByCreatedAtDesc(UUID userId);

    @EntityGraph(attributePaths = {"plan", "plan.features"})
    @Query("SELECT s FROM Subscription s WHERE s.status = :status AND s.expiresAt <= :now")
    List<Subscription> findExpiredSubscriptions(@Param("status") SubscriptionStatus status, @Param("now") Instant now);

    @org.springframework.data.jpa.repository.Modifying
    @Query("UPDATE Subscription s SET s.status = :status WHERE s.id IN :ids")
    int bulkUpdateStatus(@Param("ids") List<UUID> ids, @Param("status") SubscriptionStatus status);

    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Subscription s SET s.status = com.searchjob.subscription.adapter.out.persistence.entity.SubscriptionStatus.EXPIRED " +
           "WHERE s.userId = :userId " +
           "AND s.status = com.searchjob.subscription.adapter.out.persistence.entity.SubscriptionStatus.ACTIVE " +
           "AND s.expiresAt <= :asOf")
    int expireOverdueByUserId(@Param("userId") UUID userId, @Param("asOf") Instant asOf);
}

