package com.searchjob.subscription.adapter.out.persistence;

import com.searchjob.subscription.adapter.out.persistence.entity.Plan;
import com.searchjob.subscription.adapter.out.persistence.entity.PlanFeature;
import com.searchjob.subscription.adapter.out.persistence.entity.ProcessedEvent;
import com.searchjob.subscription.adapter.out.persistence.entity.Subscription;
import com.searchjob.subscription.adapter.out.persistence.entity.SubscriptionStatus;
import com.searchjob.subscription.adapter.out.persistence.entity.UsageCounter;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SubscriptionPersistenceMapperTest {

    @Test
    void maps_persistence_entities_to_domain_models() {
        UUID planId = UUID.randomUUID();
        Plan planEntity = new Plan(planId, "BASIC", "Basic", "Plan",
                BigDecimal.valueOf(499000), "VND", 30, true);
        planEntity.addFeature(new PlanFeature(planEntity, "JOB_POST_LIMIT", "10"));

        com.searchjob.subscription.domain.model.Plan plan = SubscriptionPersistenceMapper.toDomain(planEntity);
        assertThat(plan.id()).isEqualTo(planId);
        assertThat(plan.features()).containsExactly(
                new com.searchjob.subscription.domain.model.PlanFeature("JOB_POST_LIMIT", "10"));

        UUID subscriptionId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Subscription subscriptionEntity = new Subscription(subscriptionId, userId, planEntity, null,
                SubscriptionStatus.ACTIVE, Instant.parse("2026-01-01T00:00:00Z"),
                Instant.parse("2026-01-31T00:00:00Z"));
        var subscription = SubscriptionPersistenceMapper.toDomain(subscriptionEntity);
        assertThat(subscription.getId()).isEqualTo(subscriptionId);
        assertThat(subscription.getUserId()).isEqualTo(userId);
        assertThat(subscription.getPlan().id()).isEqualTo(planId);
        assertThat(subscription.getStatus())
                .isEqualTo(com.searchjob.subscription.domain.model.SubscriptionStatus.ACTIVE);

        UsageCounter usageEntity = new UsageCounter(subscriptionEntity, "JOB_POST_LIMIT", 4,
                subscription.getStartedAt(), subscription.getExpiresAt());
        usageEntity.setId(17L);
        usageEntity.setBonusLimit(2);
        var usage = SubscriptionPersistenceMapper.toDomain(usageEntity);
        assertThat(usage.getId()).isEqualTo(17L);
        assertThat(usage.getSubscriptionId()).isEqualTo(subscriptionId);
        assertThat(usage.getUsedCount()).isEqualTo(4);
        assertThat(usage.getBonusLimit()).isEqualTo(2);

        ProcessedEvent eventEntity = new ProcessedEvent("payment.completed:order:x",
                "payment.completed", UUID.randomUUID(), subscriptionId);
        var event = SubscriptionPersistenceMapper.toDomain(eventEntity);
        assertThat(event.eventKey()).isEqualTo(eventEntity.getEventKey());
        assertThat(event.subscriptionId()).isEqualTo(subscriptionId);
    }

    @Test
    void maps_domain_subscription_back_to_persistence_entity() {
        UUID planId = UUID.randomUUID();
        Plan planEntity = new Plan(planId, "FREE", "Free", null,
                BigDecimal.ZERO, "VND", 30, true);
        var plan = SubscriptionPersistenceMapper.toDomain(planEntity);
        var domainSubscription = new com.searchjob.subscription.domain.model.Subscription(
                UUID.randomUUID(), UUID.randomUUID(), plan, null,
                com.searchjob.subscription.domain.model.SubscriptionStatus.UPGRADED,
                Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-02-01T00:00:00Z"));

        Subscription entity = SubscriptionPersistenceMapper.toEntity(domainSubscription, planEntity);

        assertThat(entity.getPlan()).isSameAs(planEntity);
        assertThat(entity.getStatus()).isEqualTo(SubscriptionStatus.UPGRADED);
        assertThat(entity.getExpiresAt()).isEqualTo(domainSubscription.getExpiresAt());
    }
}
