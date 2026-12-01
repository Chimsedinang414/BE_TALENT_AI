package com.searchjob.subscription.domain.model;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Lightweight domain view of a Plan — no JPA annotations, no Spring dependencies.
 *
 * @param id           plan UUID
 * @param code         e.g. FREE, BASIC, PRO
 * @param name         display name
 * @param description  marketing description
 * @param price        in VND (BigDecimal to avoid rounding)
 * @param currency     ISO 4217 code, default "VND"
 * @param durationDays subscription length in days
 * @param isActive     whether the plan is purchasable
 * @param features     feature limits as key/limitValue pairs
 */
public record PlanSummary(
        UUID id,
        String code,
        String name,
        String description,
        BigDecimal price,
        String currency,
        Integer durationDays,
        Boolean isActive,
        List<FeatureLimit> features
) {
    /**
     * Value object representing one feature quota entry in a plan.
     *
     * @param featureKey  e.g. JOB_POSTING_LIMIT
     * @param limitValue  e.g. "10", "UNLIMITED", "true"
     */
    public record FeatureLimit(String featureKey, String limitValue) {}
}
