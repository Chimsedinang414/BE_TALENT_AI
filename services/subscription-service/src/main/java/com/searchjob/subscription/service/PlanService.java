package com.searchjob.subscription.service;

import com.searchjob.subscription.dto.response.PlanResponse;
import com.searchjob.subscription.entity.Plan;
import com.searchjob.subscription.exception.PlanNotFoundException;
import com.searchjob.subscription.repository.PlanRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class PlanService {

    private final PlanRepository planRepository;

    public PlanService(PlanRepository planRepository) {
        this.planRepository = planRepository;
    }

    @Transactional(readOnly = true)
    public List<PlanResponse> getAllActivePlans() {
        return planRepository.findAllActiveWithFeatures()
                .stream()
                .map(PlanResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public PlanResponse getPlanByCode(String code) {
        Plan plan = planRepository.findByCodeWithFeatures(code)
                .orElseThrow(() -> new PlanNotFoundException("Không tìm thấy gói dịch vụ với mã: " + code));
        return PlanResponse.from(plan);
    }

    @Transactional(readOnly = true)
    public Plan getPlanById(UUID id) {
        return planRepository.findByIdWithFeatures(id)
                .orElseThrow(() -> new PlanNotFoundException("Không tìm thấy gói dịch vụ với ID: " + id));
    }

    @Transactional(readOnly = true)
    public Plan findPlanByIdOrCode(String idOrCode) {
        try {
            UUID id = UUID.fromString(idOrCode);
            return planRepository.findByIdWithFeatures(id)
                    .orElseGet(() -> planRepository.findByCodeWithFeatures(idOrCode)
                            .orElseThrow(() -> new PlanNotFoundException("Không tìm thấy gói: " + idOrCode)));
        } catch (IllegalArgumentException e) {
            return planRepository.findByCodeWithFeatures(idOrCode)
                    .orElseThrow(() -> new PlanNotFoundException("Không tìm thấy gói: " + idOrCode));
        }
    }
}

