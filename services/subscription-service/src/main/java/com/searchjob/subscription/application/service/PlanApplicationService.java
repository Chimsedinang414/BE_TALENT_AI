package com.searchjob.subscription.application.service;

import com.searchjob.subscription.domain.model.PlanSummary;
import com.searchjob.subscription.domain.port.in.PlanUseCase;
import com.searchjob.subscription.domain.port.out.PlanRepositoryPort;
import com.searchjob.subscription.entity.Plan;
import com.searchjob.subscription.entity.PlanFeature;
import com.searchjob.subscription.exception.PlanNotFoundException;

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
        List<PlanSummary.FeatureLimit> features = plan.getFeatures() == null ? List.of()
                : plan.getFeatures().stream()
                        .map(f -> new PlanSummary.FeatureLimit(f.getFeatureKey(), f.getLimitValue()))
                        .toList();
        return new PlanSummary(
                plan.getId(), plan.getCode(), plan.getName(), plan.getDescription(),
                plan.getPrice(), plan.getCurrency(), plan.getDurationDays(),
                plan.getIsActive(), features);
    }
}
