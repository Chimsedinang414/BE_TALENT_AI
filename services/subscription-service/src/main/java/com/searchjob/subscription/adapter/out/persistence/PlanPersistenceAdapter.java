package com.searchjob.subscription.adapter.out.persistence;

import com.searchjob.subscription.application.port.out.PlanRepositoryPort;
import com.searchjob.subscription.adapter.out.persistence.repository.PlanRepository;
import com.searchjob.subscription.domain.model.Plan;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Outbound persistence adapter for Plan: delegates to the existing Spring Data JPA repository.
 */
public class PlanPersistenceAdapter implements PlanRepositoryPort {

    private final PlanRepository planRepository;

    public PlanPersistenceAdapter(PlanRepository planRepository) {
        this.planRepository = planRepository;
    }

    @Override
    public Optional<Plan> findByIdWithFeatures(UUID id) {
        return planRepository.findByIdWithFeatures(id).map(SubscriptionPersistenceMapper::toDomain);
    }

    @Override
    public Optional<Plan> findByCodeWithFeatures(String code) {
        return planRepository.findByCodeWithFeatures(code).map(SubscriptionPersistenceMapper::toDomain);
    }

    @Override
    public List<Plan> findAllActiveWithFeatures() {
        return planRepository.findAllActiveWithFeatures().stream()
                .map(SubscriptionPersistenceMapper::toDomain)
                .toList();
    }
}
