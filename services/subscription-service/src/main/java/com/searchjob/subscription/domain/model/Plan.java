package com.searchjob.subscription.domain.model;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record Plan(
        UUID id,
        String code,
        String name,
        String description,
        BigDecimal price,
        String currency,
        Integer durationDays,
        Boolean active,
        List<PlanFeature> features
) {
    public Plan {
        features = features == null ? List.of() : List.copyOf(features);
    }
}
