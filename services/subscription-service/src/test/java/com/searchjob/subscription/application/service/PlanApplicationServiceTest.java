package com.searchjob.subscription.application.service;

import com.searchjob.subscription.domain.model.PlanSummary;
import com.searchjob.subscription.domain.port.out.PlanRepositoryPort;
import com.searchjob.subscription.entity.Plan;
import com.searchjob.subscription.entity.PlanFeature;
import com.searchjob.subscription.exception.PlanNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlanApplicationServiceTest {

    private PlanApplicationService planService;

    @BeforeEach
    void setUp() {
        FakePlanPort planPort = new FakePlanPort();
        Plan basic = new Plan(
                UUID.fromString("4a7f01c8-8924-42b7-a38f-9a489d81d290"),
                "BASIC", "Gói Tiêu Chuẩn", "Mô tả",
                BigDecimal.valueOf(499000), "VND", 30, true
        );
        basic.addFeature(new PlanFeature(basic, "MAX_POSTS", "10"));
        basic.addFeature(new PlanFeature(basic, "AI_MATCHING", "true"));
        planPort.store.put(basic.getId(), basic);
        planService = new PlanApplicationService(planPort);
    }

    @Test
    @DisplayName("should return all active plans")
    void should_return_all_active_plans() {
        List<PlanSummary> plans = planService.getAllActivePlans();
        assertThat(plans).hasSize(1);
        assertThat(plans.get(0).code()).isEqualTo("BASIC");
        assertThat(plans.get(0).features()).extracting(PlanSummary.FeatureLimit::featureKey)
                .containsExactlyInAnyOrder("MAX_POSTS", "AI_MATCHING");
    }

    @Test
    @DisplayName("should return plan by code")
    void should_return_plan_by_code() {
        PlanSummary plan = planService.getPlanByCode("BASIC");
        assertThat(plan).isNotNull();
        assertThat(plan.name()).isEqualTo("Gói Tiêu Chuẩn");
    }

    @Test
    @DisplayName("should throw PlanNotFoundException when plan code does not exist")
    void should_throw_when_plan_code_not_found() {
        assertThatThrownBy(() -> planService.getPlanByCode("NON_EXISTENT"))
                .isInstanceOf(PlanNotFoundException.class)
                .hasMessageContaining("NON_EXISTENT");
    }

    private static class FakePlanPort implements PlanRepositoryPort {
        final Map<UUID, Plan> store = new HashMap<>();

        @Override
        public Optional<Plan> findByIdWithFeatures(UUID id) {
            return Optional.ofNullable(store.get(id));
        }

        @Override
        public Optional<Plan> findByCodeWithFeatures(String code) {
            return store.values().stream().filter(p -> p.getCode().equalsIgnoreCase(code)).findFirst();
        }

        @Override
        public List<Plan> findAllActiveWithFeatures() {
            return store.values().stream().filter(p -> Boolean.TRUE.equals(p.getIsActive())).toList();
        }
    }
}
