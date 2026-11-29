package com.searchjob.subscription.adapter.out.persistence.repository;

import com.searchjob.subscription.adapter.out.persistence.entity.UsageCounter;
import jakarta.persistence.LockModeType;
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
public interface UsageCounterRepository extends JpaRepository<UsageCounter, Long> {

    List<UsageCounter> findBySubscriptionId(UUID subscriptionId);

    Optional<UsageCounter> findBySubscriptionIdAndFeatureKey(UUID subscriptionId, String featureKey);

    Optional<UsageCounter> findBySubscriptionIdAndFeatureKeyAndPeriodStart(
            UUID subscriptionId, String featureKey, Instant periodStart);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM UsageCounter u WHERE u.subscription.id = :subscriptionId AND u.featureKey = :featureKey")
    Optional<UsageCounter> findBySubscriptionIdAndFeatureKeyWithLock(
            @Param("subscriptionId") UUID subscriptionId, @Param("featureKey") String featureKey);
}

