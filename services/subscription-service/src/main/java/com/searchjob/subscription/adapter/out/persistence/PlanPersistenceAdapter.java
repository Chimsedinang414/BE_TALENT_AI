package com.searchjob.subscription.adapter.out.persistence;

import com.searchjob.subscription.domain.port.out.PlanRepositoryPort;
import com.searchjob.subscription.entity.Plan;
import com.searchjob.subscription.repository.PlanRepository;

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
        return planRepository.findByIdWithFeatures(id);
    }

    @Override
    public Optional<Plan> findByCodeWithFeatures(String code) {
        return planRepository.findByCodeWithFeatures(code);
    }

    @Override
    public List<Plan> findAllActiveWithFeatures() {
        return planRepository.findAllActiveWithFeatures();
    }
}
