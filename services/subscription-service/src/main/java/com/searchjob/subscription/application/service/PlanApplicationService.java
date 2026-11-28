package com.searchjob.subscription.application.service;

import com.searchjob.subscription.domain.model.PlanSummary;
import com.searchjob.subscription.application.port.in.PlanUseCase;
import com.searchjob.subscription.application.port.out.PlanRepositoryPort;
import com.searchjob.subscription.domain.exception.PlanNotFoundException;
import com.searchjob.subscription.domain.model.Plan;

import java.util.List;

/**
 * Application service implementing plan use cases.
 * No Spring annotations — wired by composition root in config package.
 */
public class PlanApplicationService implements PlanUseCase {

    private final PlanRepositoryPort planRepository;

    public PlanApplicationService(PlanRepositoryPort planRepository) {
        this.planRepository = planRepository;
    }

    @Override
    public List<PlanSummary> getAllActivePlans() {
        return planRepository.findAllActiveWithFeatures()
                .stream()
                .map(this::toSummary)
                .toList();
    }

    @Override
    public PlanSummary getPlanByCode(String code) {
        Plan plan = planRepository.findByCodeWithFeatures(code)
                .orElseThrow(() -> new PlanNotFoundException("Không tìm thấy gói dịch vụ với mã: " + code));
        return toSummary(plan);
    }

    private PlanSummary toSummary(Plan plan) {
        List<PlanSummary.FeatureLimit> features = plan.features().stream()
                        .map(f -> new PlanSummary.FeatureLimit(f.featureKey(), f.limitValue()))
                        .toList();
        return new PlanSummary(
                plan.id(), plan.code(), plan.name(), plan.description(),
                plan.price(), plan.currency(), plan.durationDays(),
                plan.active(), features);
    }
}
