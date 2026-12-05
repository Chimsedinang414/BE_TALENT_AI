package com.searchjob.subscription.adapter.out.persistence;

import com.searchjob.subscription.domain.model.Plan;
import com.searchjob.subscription.domain.model.PlanFeature;
import com.searchjob.subscription.domain.model.ProcessedEvent;
import com.searchjob.subscription.domain.model.Subscription;
import com.searchjob.subscription.domain.model.SubscriptionStatus;
import com.searchjob.subscription.domain.model.UsageCounter;

import java.util.List;

final class SubscriptionPersistenceMapper {

    private SubscriptionPersistenceMapper() {}

    static Plan toDomain(com.searchjob.subscription.adapter.out.persistence.entity.Plan entity) {
        List<PlanFeature> features = entity.getFeatures() == null ? List.of()
                : entity.getFeatures().stream()
                        .map(feature -> new PlanFeature(feature.getFeatureKey(), feature.getLimitValue()))
                        .toList();
        return new Plan(entity.getId(), entity.getCode(), entity.getName(), entity.getDescription(),
                entity.getPrice(), entity.getCurrency(), entity.getDurationDays(), entity.getIsActive(), features);
    }

    static Subscription toDomain(com.searchjob.subscription.adapter.out.persistence.entity.Subscription entity) {
        Subscription result = new Subscription(entity.getId(), entity.getUserId(), toDomain(entity.getPlan()),
                entity.getOrderId(), SubscriptionStatus.valueOf(entity.getStatus().name()),
                entity.getStartedAt(), entity.getExpiresAt());
        result.setCompanyId(entity.getCompanyId());
        return result;
    }

    static com.searchjob.subscription.adapter.out.persistence.entity.Subscription toEntity(
            Subscription subscription,
            com.searchjob.subscription.adapter.out.persistence.entity.Plan plan) {
        var result = new com.searchjob.subscription.adapter.out.persistence.entity.Subscription(
                subscription.getId(), subscription.getUserId(), plan, subscription.getOrderId(),
                com.searchjob.subscription.adapter.out.persistence.entity.SubscriptionStatus
                        .valueOf(subscription.getStatus().name()),
                subscription.getStartedAt(), subscription.getExpiresAt());
        result.setCompanyId(subscription.getCompanyId());
        return result;
    }

    static UsageCounter toDomain(com.searchjob.subscription.adapter.out.persistence.entity.UsageCounter entity) {
        return new UsageCounter(entity.getId(), entity.getSubscription().getId(), entity.getFeatureKey(),
                entity.getUsedCount() == null ? 0 : entity.getUsedCount(), entity.getBonusLimit(),
                entity.getPeriodStart(), entity.getPeriodEnd());
    }

    static com.searchjob.subscription.adapter.out.persistence.entity.UsageCounter toEntity(
            UsageCounter counter,
            com.searchjob.subscription.adapter.out.persistence.entity.Subscription subscription) {
        com.searchjob.subscription.adapter.out.persistence.entity.UsageCounter entity =
                new com.searchjob.subscription.adapter.out.persistence.entity.UsageCounter();
        entity.setId(counter.getId());
        entity.setSubscription(subscription);
        entity.setFeatureKey(counter.getFeatureKey());
        entity.setUsedCount(counter.getUsedCount());
        entity.setBonusLimit(counter.getBonusLimit());
        entity.setPeriodStart(counter.getPeriodStart());
        entity.setPeriodEnd(counter.getPeriodEnd());
        return entity;
    }

    static ProcessedEvent toDomain(
            com.searchjob.subscription.adapter.out.persistence.entity.ProcessedEvent entity) {
        return new ProcessedEvent(entity.getEventKey(), entity.getEventType(),
                entity.getOrderId(), entity.getSubscriptionId());
    }

    static com.searchjob.subscription.adapter.out.persistence.entity.ProcessedEvent toEntity(
            ProcessedEvent event) {
        return new com.searchjob.subscription.adapter.out.persistence.entity.ProcessedEvent(
                event.eventKey(), event.eventType(), event.orderId(), event.subscriptionId());
    }
}
