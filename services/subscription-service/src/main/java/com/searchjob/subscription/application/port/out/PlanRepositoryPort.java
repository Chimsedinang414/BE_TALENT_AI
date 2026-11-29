package com.searchjob.subscription.application.port.out;

import com.searchjob.subscription.domain.model.Plan;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Outbound port: plan persistence operations.
 * Implemented by the JPA persistence adapter.
 */
public interface PlanRepositoryPort {

    Optional<Plan> findByIdWithFeatures(UUID id);

    Optional<Plan> findByCodeWithFeatures(String code);

    List<Plan> findAllActiveWithFeatures();
}
