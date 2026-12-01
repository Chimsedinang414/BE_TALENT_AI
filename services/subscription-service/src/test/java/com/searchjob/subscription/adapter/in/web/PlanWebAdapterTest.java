package com.searchjob.subscription.adapter.in.web;

import com.searchjob.subscription.domain.model.PlanSummary;
import com.searchjob.subscription.application.port.in.PlanUseCase;
import com.searchjob.subscription.adapter.in.web.GlobalExceptionHandler;
import com.searchjob.subscription.domain.exception.PlanNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PlanWebAdapterTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        PlanWebAdapter controller = new PlanWebAdapter(new StubPlanUseCase());
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("GET /api/v1/plans returns 200 OK with list of plans")
    void should_return_all_plans() throws Exception {
        mockMvc.perform(get("/api/v1/plans"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].code").value("BASIC"))
                .andExpect(jsonPath("$[0].price").value(499000));
    }

    @Test
    @DisplayName("GET /api/v1/plans/{code} returns 200 OK with plan details")
    void should_return_plan_by_code() throws Exception {
        mockMvc.perform(get("/api/v1/plans/BASIC"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("BASIC"))
                .andExpect(jsonPath("$.features.MAX_POSTS").value(10));
    }

    @Test
    @DisplayName("GET /api/v1/plans/{code} returns 404 NOT_FOUND when code does not exist")
    void should_return_404_when_plan_not_found() throws Exception {
        mockMvc.perform(get("/api/v1/plans/UNKNOWN"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PLAN_NOT_FOUND"));
    }

    private static class StubPlanUseCase implements PlanUseCase {
        private final PlanSummary basic = new PlanSummary(
                UUID.randomUUID(),
                "BASIC",
                "Gói Tiêu Chuẩn",
                "Desc",
                BigDecimal.valueOf(499000),
                "VND",
                30,
                true,
                List.of(
                        new PlanSummary.FeatureLimit("MAX_POSTS", "10"),
                        new PlanSummary.FeatureLimit("AI_MATCHING", "true")
                )
        );

        @Override
        public List<PlanSummary> getAllActivePlans() {
            return List.of(basic);
        }

        @Override
        public PlanSummary getPlanByCode(String code) {
            if ("BASIC".equalsIgnoreCase(code)) {
                return basic;
            }
            throw new PlanNotFoundException("Plan not found: " + code);
        }
    }
}
